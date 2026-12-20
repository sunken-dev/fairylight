package fairylight.sunken.dev.ui.organizer

import fairylight.sunken.dev.ui.common.screenTitle
import fairylight.sunken.dev.ui.common.StickyBar
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.content.pm.PackageManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.annotation.SuppressLint
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import android.view.WindowManager
import fairylight.sunken.dev.nfc.NfcInvite
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import fairylight.sunken.dev.ui.common.liveArea
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.isTraversalGroup
import fairylight.sunken.dev.ui.codes.QR_MIN_SIZE
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fairylight.core.event.CodeFormat
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.R
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.ui.codes.QrCodeImage
import fairylight.sunken.dev.ui.codes.qrMatrix
import fairylight.sunken.dev.ui.codes.shareEntranceQr
import fairylight.sunken.dev.ui.codes.shareTeamQr
import fairylight.sunken.dev.ui.common.SlideToConfirm
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Surface
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import fairylight.sunken.dev.ui.common.WarningBanner
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** No code needs more room than this to be read. */
private val QR_MAX_SIZE = 480.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodesScreen(team: TeamCode, onNewVersion: () -> Unit, onBack: () -> Unit, onGoToEvent: () -> Unit = onBack) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val shareTitle = stringResource(R.string.codes_entrance)
    val teamShareTitle = stringResource(R.string.codes_team)
    KeepScreenBright()
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                modifier = Modifier.screenTitle(stringResource(R.string.codes_title)),
                title = { Text(stringResource(R.string.codes_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
            )
        },
        bottomBar = {
            // The obvious way on to the event; the back gesture still works too.
            StickyBar {
                Button(onClick = onGoToEvent, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.codes_go_to_event)) }
            }
        },
    ) { padding ->
        CodesContent(
            team = team,
            onShareEntrance = { shareEntranceQr(context, it, shareTitle, resources.getString(R.string.share_code_message, team.event.name, it)) },
            onNewVersion = onNewVersion,
            modifier = Modifier.padding(padding),
            onShareTeam = { shareTeamQr(context, it, teamShareTitle, resources.getString(R.string.team_share_message, team.event.name)) },
            offerByNfc = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION) },
            nfcOn = rememberNfcOn(),
            onTurnOnNfc = { openNfcSettings(context) },
        )
    }
}

/** Entrance code (public, shareable) and team code (secret, screen only) for one event. */
@Composable
fun CodesContent(
    team: TeamCode,
    onShareEntrance: (String) -> Unit,
    onNewVersion: () -> Unit,
    modifier: Modifier = Modifier,
    onShareTeam: (String) -> Unit = {},
    /** Whether this phone can hand over the code on screen by NFC (host card emulation). */
    offerByNfc: Boolean = false,
    /** Whether NFC is switched on; while it is off, nothing goes out and a line below the Share by NFC button says so. */
    nfcOn: Boolean = true,
    onTurnOnNfc: () -> Unit = {},
) {
    // One page per tab: swiping sideways turns them under the finger, the tabs follow.
    val pages = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    var confirming by rememberSaveable { mutableStateOf(false) }
    var sharingTeam by rememberSaveable { mutableStateOf(false) }
    var confirmingNfc by rememberSaveable { mutableStateOf(false) }
    // The guest code goes by NFC whenever its tab is shown, until stopped while this screen is open.
    var guestByNfc by rememberSaveable { mutableStateOf(true) }
    // The team code goes by NFC only once confirmed, and only until stopped or the tab is left.
    var teamByNfc by rememberSaveable { mutableStateOf(false) }
    // After the team code's warning, keyboard and d-pad focus goes back to the NFC button.
    val nfcButton = remember { FocusRequester() }
    var focusNfcButton by remember { mutableStateOf(false) }
    LaunchedEffect(focusNfcButton) {
        if (!focusNfcButton) return@LaunchedEffect
        nfcButton.requestFocus()
        focusNfcButton = false
    }
    val entranceText = remember(team) { CodeFormat.encodeEntrance(EventKeys.entranceFor(team)) }
    val teamText = remember(team) { CodeFormat.encodeTeam(team) }
    // Made once per screen, so switching tabs does not encode them again; the team code's only once shown.
    val entranceMatrix = remember(entranceText) { qrMatrix(entranceText) }
    val teamMatrix = remember(teamText) { lazy { qrMatrix(teamText) } }
    val expiry = fairylight.sunken.dev.ui.team.dateAndTime(Instant.ofEpochMilli(team.event.expiresAtMillis).atZone(ZoneId.systemDefault()))
    val labels = listOf(stringResource(R.string.codes_entrance), stringResource(R.string.codes_team))

    // The team code shows only when asked for: by its tab or its Show button, never by a stray swipe.
    // Every time the pages come to rest on the guest code, the team code is covered again.
    var teamRevealed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pages) {
        snapshotFlow { !pages.isScrollInProgress && pages.currentPage == 0 }.collect { atRestOnGuest ->
            if (!atRestOnGuest) return@collect
            teamByNfc = false
            teamRevealed = false
        }
    }
    // The tab in view once a swipe or a tap has come to rest.
    val shown = pages.settledPage
    val selectTab = { index: Int ->
        if (index == 0) teamByNfc = false else teamRevealed = true
        scope.launch { if (reducedMotion) pages.scrollToPage(index) else pages.animateScrollToPage(index) }
    }
    val teamInView by remember { derivedStateOf { pages.currentPage == 1 || pages.currentPageOffsetFraction != 0f } }
    if (teamInView) BlockScreenshots()
    val byNfc = offerByNfc && if (shown == 1) teamByNfc else guestByNfc
    if (offerByNfc) {
        // The public guest code while it is on screen; the team code only after its warning and slide.
        val offered = if (!byNfc) null else if (shown == 1) teamText else entranceText
        // Only while the screen is in front: in the background the phone must not hand out codes.
        LifecycleResumeEffect(offered) {
            NfcInvite.offered = offered
            onPauseOrDispose { NfcInvite.offered = null }
        }
    }
    val tabs = @Composable {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = pages.currentPage == index,
                    onClick = { selectTab(index) },
                    shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                    icon = {},
                ) { Text(label) }
            }
        }
    }
    val code = @Composable { page: Int, codeModifier: Modifier ->
        val isTeam = page == 1
        if (isTeam && !teamRevealed) {
            TeamCodeCover(onShow = { teamRevealed = true }, modifier = codeModifier.ignoringSidewaysDrags())
        } else {
            QrCodeImage(
                matrix = if (isTeam) teamMatrix.value else entranceMatrix,
                contentDescription = stringResource(if (isTeam) R.string.codes_team_description else R.string.codes_entrance_description, team.event.name),
                modifier = codeModifier.ignoringSidewaysDrags(),
            )
        }
    }
    val nfc = @Composable { page: Int ->
        if (offerByNfc) {
            val isTeam = page == 1
            val on = if (isTeam) teamByNfc else guestByNfc
            NfcShare(
                on = on,
                nfcOn = nfcOn,
                onToggle = {
                    when {
                        on -> if (isTeam) teamByNfc = false else guestByNfc = false
                        isTeam -> confirmingNfc = true
                        else -> guestByNfc = true
                    }
                },
                onTurnOn = onTurnOnNfc,
                focus = nfcButton.takeIf { isTeam },
                clickLabel = if (isTeam && !on) stringResource(R.string.codes_nfc_read_warning) else null,
            )
        }
    }
    val details = @Composable { page: Int ->
        Text(
            stringResource(R.string.codes_info, team.event.version, expiry),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (page == 1) {
            WarningBanner(stringResource(R.string.codes_team_warning))
            // One tight group, like the tools on the More tab.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { sharingTeam = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.codes_team_share))
                }
                nfc(page)
                OutlinedButton(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.codes_new_version))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                // Secondary to "Go to event", the screen's one main button.
                FilledTonalButton(onClick = { onShareEntrance(entranceText) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.codes_share))
                }
                nfc(page)
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val room = maxHeight
        if (maxWidth > maxHeight) {
            // Held sideways: the whole code as large as the height allows, everything else beside it.
            // Only below its smallest readable size does the code's side scroll.
            val codeSize = minOf(room - 32.dp, maxWidth / 2, QR_MAX_SIZE).coerceAtLeast(QR_MIN_SIZE)
            SidewaysCodes(room = room, codeSize = codeSize, pages = pages, tabs = tabs, code = code, details = details)
        } else {
            UprightCodes(pages = pages, tabs = tabs, code = code, details = details)
        }
    }

    if (sharingTeam) {
        TeamShareDialog(
            onShare = {
                sharingTeam = false
                onShareTeam(teamText)
            },
            onDismiss = { sharingTeam = false },
        )
    }

    if (confirmingNfc) {
        TeamShareDialog(
            title = stringResource(R.string.codes_team_nfc_title),
            warning = stringResource(R.string.codes_team_nfc_warning),
            onShare = {
                confirmingNfc = false
                teamByNfc = true
                focusNfcButton = true
            },
            onDismiss = { confirmingNfc = false },
        )
    }

    if (confirming) {
        NewVersionDialog(
            onCreate = {
                confirming = false
                onNewVersion()
            },
            onDismiss = { confirming = false },
        )
    }
}

/** Sideways drags that start here do nothing: a hand holding out a code never turns the page. */
private fun Modifier.ignoringSidewaysDrags(): Modifier = pointerInput(Unit) {
    detectHorizontalDragGestures { change, _ -> change.consume() }
}

/**
 * In the team code's place until asked for, so a swipe alone never puts the event's master key on screen.
 * A tap anywhere on it shows the code; the button inside only marks it as tappable.
 */
@Composable
private fun TeamCodeCover(onShow: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onShow)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Surface(
                shape = ButtonDefaults.outlinedShape,
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.primary,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text(
                    stringResource(R.string.codes_team_show),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.heightIn(min = ButtonDefaults.MinHeight).padding(ButtonDefaults.ContentPadding).wrapContentHeight(),
                )
            }
        }
    }
}

/**
 * Held sideways: on each page the whole code of [codeSize] on the left, the details on the right
 * below the [tabs], which stay put while the pages turn. Each side scrolls on its own in [room].
 */
@Composable
private fun SidewaysCodes(
    room: Dp,
    codeSize: Dp,
    pages: PagerState,
    tabs: @Composable () -> Unit,
    code: @Composable (page: Int, Modifier) -> Unit,
    details: @Composable (page: Int) -> Unit,
) {
    SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
        val margin = 16.dp.roundToPx()
        val codeColumn = (codeSize + 32.dp).roundToPx()
        val shownTabs = subcompose(CodesPart.Tabs) {
            Box(Modifier.semantics { isTraversalGroup = true; traversalIndex = -1f }) { tabs() }
        }.single().measure(Constraints(maxWidth = constraints.maxWidth - codeColumn - 2 * margin))
        val belowTabs = (shownTabs.height + margin).toDp()
        val tabsArea = Rect(
            Offset((codeColumn + margin).toFloat(), margin.toFloat()),
            Size(shownTabs.width.toFloat(), shownTabs.height.toFloat()),
        )
        val shownPages = subcompose(CodesPart.Pages) {
            HorizontalPager(pages, Modifier.fillMaxSize().clip(ExceptArea(tabsArea))) { page ->
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.semantics { isTraversalGroup = true }.verticalScroll(rememberScrollState()).heightIn(min = room).padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                    ) { code(page, Modifier.size(codeSize)) }
                    Column(
                        Modifier.weight(1f).padding(top = belowTabs).semantics { isTraversalGroup = true }.verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { details(page) }
                }
            }
        }.single().measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            shownPages.place(0, 0)
            shownTabs.place(codeColumn + margin, margin)
        }
    }
}

private enum class CodesPart { Tabs, Pages }

/** The whole of a layer but [hole], so a page sliding in is cut off where the fixed tabs sit. */
internal class ExceptArea(private val hole: Rect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val whole = Path().apply { addRect(Rect(Offset.Zero, size)) }
        val cut = Path().apply { addRect(hole) }
        return Outline.Generic(Path.combine(PathOperation.Difference, whole, cut))
    }
}

/**
 * Upright: the [tabs], then pages with the code and the details one below the other, each page
 * scrolling on its own when they do not fit. The code is as wide as the screen allows but no taller
 * than leaves it whole below the tabs, so it shows in full without scrolling; never below its
 * smallest readable size.
 */
@Composable
private fun UprightCodes(
    pages: PagerState,
    tabs: @Composable () -> Unit,
    code: @Composable (page: Int, Modifier) -> Unit,
    details: @Composable (page: Int) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)) { tabs() }
        BoxWithConstraints(Modifier.weight(1f)) {
            val size = minOf(maxWidth - 32.dp, QR_MAX_SIZE, (maxHeight - 32.dp).coerceAtLeast(QR_MIN_SIZE))
            HorizontalPager(pages, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { page ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    code(page, Modifier.size(size))
                    details(page)
                }
            }
        }
    }
}

/**
 * The button that hands over the code on screen by NFC: while it goes out ([on]) it is light, reads
 * "Sharing by NFC" with the NFC icon, and pressing it stops; otherwise it starts it. Screen readers hear it as a switch
 * that is on or off. While NFC is switched off on the phone ([nfcOn]), a line below says so and
 * leads to turning it on, whether the button is on or off, so pressing it never moves anything;
 * screen readers hear that line politely. [clickLabel] tells screen readers what a tap does when it
 * does not simply switch.
 */
@Composable
private fun NfcShare(on: Boolean, nfcOn: Boolean, onToggle: () -> Unit, onTurnOn: () -> Unit, focus: FocusRequester?, clickLabel: String? = null) {
    val turnOnDescription = stringResource(R.string.codes_nfc_turn_on_description)
    val state = stringResource(if (on) R.string.codes_nfc_state_on else R.string.codes_nfc_state_off)
    Column(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = onToggle,
            colors = if (on) {
                ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface)
            } else {
                ButtonDefaults.outlinedButtonColors()
            },
            modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics {
                role = Role.Switch
                toggleableState = ToggleableState(on)
                stateDescription = state
                if (clickLabel != null) {
                    onClick(label = clickLabel) {
                        onToggle()
                        true
                    }
                }
            },
        ) {
            // Both labels are laid out, so the button keeps its size; only the one that applies shows.
            Box(contentAlignment = Alignment.Center) {
                NfcLabel(sharing = true, shown = on)
                NfcLabel(sharing = false, shown = !on)
            }
        }
        // Stays composed while empty: screen readers announce a change of a node they know.
        Box(Modifier.fillMaxWidth().liveArea()) {
            if (!nfcOn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.codes_nfc_off),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                    )
                    TextButton(onClick = onTurnOn, modifier = Modifier.semantics { contentDescription = turnOnDescription }) {
                        Text(stringResource(R.string.codes_nfc_turn_on))
                    }
                }
            }
        }
    }
}

/** "Sharing by NFC" with the NFC icon, or "Share by NFC"; when not [shown], it only takes its room. */
@Composable
private fun NfcLabel(sharing: Boolean, shown: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (shown) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
    ) {
        if (sharing) {
            Icon(painterResource(R.drawable.ic_nfc), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        }
        Text(stringResource(if (sharing) R.string.codes_nfc_sharing else R.string.codes_nfc_start), textAlign = TextAlign.Center)
    }
}

/**
 * The team code is the event's master key: sharing it needs reading what that means and then
 * sliding the handle all the way to the end, so it never happens by a stray tap.
 */
@Composable
private fun TeamShareDialog(
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.team_share_title),
    warning: String = stringResource(R.string.team_share_warning),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(warning, style = MaterialTheme.typography.bodyLarge)
                SlideToConfirm(stringResource(R.string.team_share_slide), onConfirmed = onShare)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

/**
 * A new team code version cuts every team phone that does not scan it off the team's messages,
 * and cannot be undone: reading what that means and sliding all the way comes first.
 */
@Composable
private fun NewVersionDialog(onCreate: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.codes_new_version_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.codes_new_version_text), style = MaterialTheme.typography.bodyLarge)
                SlideToConfirm(stringResource(R.string.codes_new_version_slide), onConfirmed = onCreate)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

/** Whether NFC is switched on, kept up to date while the screen is in front. */
@Composable
private fun rememberNfcOn(): Boolean {
    val context = LocalContext.current
    val adapter = remember(context) { NfcAdapter.getDefaultAdapter(context) }
    var on by remember { mutableStateOf(adapter?.isEnabled == true) }
    LifecycleResumeEffect(adapter) {
        on = adapter?.isEnabled == true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                on = intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, NfcAdapter.STATE_OFF) == NfcAdapter.STATE_ON
            }
        }
        // Sent by the NFC stack, a privileged app rather than the system itself, so only an exported
        // receiver hears it; it is a protected broadcast, which no other app can send.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        onPauseOrDispose { context.unregisterReceiver(receiver) }
    }
    return on
}

/**
 * Where "Turn on" leads on Android [sdk], best first: from Android 10 on the NFC panel over the app,
 * then the NFC settings, then, as some phones have neither, the wireless settings.
 */
@SuppressLint("InlinedApi") // The panel's action is a string compiled in, offered only from Android 10 on.
internal fun nfcSwitches(sdk: Int = Build.VERSION.SDK_INT): List<Intent> = buildList {
    if (sdk >= Build.VERSION_CODES.Q) add(Intent(Settings.Panel.ACTION_NFC))
    add(Intent(Settings.ACTION_NFC_SETTINGS))
    add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
}

/** The first of [nfcSwitches] this phone has. */
private fun openNfcSettings(context: Context) {
    for (switch in nfcSwitches()) {
        try {
            context.startActivity(switch)
            return
        } catch (_: ActivityNotFoundException) {
            // Not on this phone: the next one.
        }
    }
}

/** The team code must never be captured: no screenshots, no recents preview while it is shown. */
@Composable
private fun BlockScreenshots() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Codes are read off this screen by other phones: keep it on and at full brightness meanwhile. */
@Composable
private fun KeepScreenBright() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val previous = window.attributes.screenBrightness
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
        onDispose {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.attributes = window.attributes.apply { screenBrightness = previous }
        }
    }
}
