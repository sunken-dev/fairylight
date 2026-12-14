package fairylight.sunken.dev.ui.guest

import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.GuestPhase
import fairylight.core.ShownPublicAlert
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuestHomeScreen(
    ui: GuestUi,
    practiceBanner: Boolean,
    onBulbTriggered: () -> Unit,
    onWristNumberSubmitted: (String) -> Unit,
    onOpenSettings: (() -> Unit)?,
    onClose: (() -> Unit)? = null,
    onScanCode: (() -> Unit)? = null,
    banner: @Composable () -> Unit = {},
    /** Pinned to the bottom over the content (practice guide); the content never moves for it. */
    bottom: (@Composable () -> Unit)? = null,
    /** Name and pronouns from Settings, offered as the name after calling. */
    myName: String? = null,
    /** Verified public alerts from the team, newest first. */
    publicAlerts: List<ShownPublicAlert> = emptyList(),
) {
    val alert = ui.alert
    val open = alert.phase == GuestPhase.SENT || alert.phase == GuestPhase.RECEIVED
    val canCall = !open || alert.showFallback
    val prefix = if (practiceBanner) stringResource(R.string.practice_prefix) else null
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                    title = { Text(stringResource(if (practiceBanner) R.string.settings_practice else R.string.app_name)) },
                    navigationIcon = {
                        if (onClose != null) {
                            IconButton(onClick = onClose) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.practice_close))
                            }
                        }
                    },
                    actions = {
                        if (onOpenSettings != null) {
                            IconButton(onClick = onOpenSettings) {
                                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                            }
                        }
                    },
                )
                if (practiceBanner) PracticeBanner()
            }
        },
    ) { padding ->
        // Room kept free under the content for [bottom]; it only grows, so changing guide texts never shift the firefly.
        var bottomReserve by remember { mutableIntStateOf(0) }
        var bannerHeight by remember { mutableIntStateOf(0) }
        val reducedMotion = LocalReducedMotion.current
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        // While nothing is happening the firefly sits in the middle of the free space; once an
        // alert is open it glides up so the status fits below. The guide's space is a fixed
        // estimate so the firefly never moves while the guide's text changes.
        val idle = alert.phase == GuestPhase.IDLE
        val guideSpace = if (bottom != null) PRACTICE_GUIDE_SPACE else 0.dp
        val free = maxHeight - with(LocalDensity.current) { bannerHeight.toDp() } - guideSpace - 32.dp
        val bandTarget = if (idle) free.coerceAtLeast(0.dp) else 0.dp
        val band = remember { Animatable(bandTarget, Dp.VectorConverter) }
        var wasIdle by remember { mutableStateOf(idle) }
        LaunchedEffect(bandTarget, idle) {
            if (idle != wasIdle && !reducedMotion) band.animateTo(bandTarget, tween(450)) else band.snapTo(bandTarget)
            wasIdle = idle
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.onSizeChanged { bannerHeight = it.height }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    banner()
                    // The newest two only, so the firefly stays reachable.
                    publicAlerts.take(2).forEach { alert -> key(alert.id.value) { PublicAlertCard(alert) } }
                }
            }
            Column(
                Modifier.fillMaxWidth().heightIn(min = band.value),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BulbButton(onTriggered = onBulbTriggered, enabled = canCall)
                Text(
                    stringResource(R.string.bulb_label),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                )
            }
            if (onScanCode != null) ScanCodeCard(onScanCode)
            stateText(alert.phase)?.let { (text, tone) ->
                GuestStatusCard(
                    text = stringResource(text),
                    tone = tone,
                    liveRegion = if (alert.phase == GuestPhase.COMING) LiveRegionMode.Assertive else LiveRegionMode.Polite,
                    announcementPrefix = prefix,
                )
            }
            if (open && !alert.hasEventCode) GuestStatusCard(stringResource(R.string.guest_no_code), StatusTone.INFO, announcementPrefix = prefix)
            if (alert.showFallback) GuestStatusCard(stringResource(R.string.guest_fallback), StatusTone.WARNING, announcementPrefix = prefix)
            if (alert.noPeersNearby) GuestStatusCard(stringResource(R.string.guest_no_peers), StatusTone.WARNING, announcementPrefix = prefix)
            if (alert.phase != GuestPhase.IDLE) {
                if (ui.wristNumberSent) {
                    GuestStatusCard(stringResource(if (ui.identity == GuestIdentity.NAME) R.string.name_sent else R.string.wrist_sent), StatusTone.INFO)
                } else if (!ui.canAddWristNumber) {
                    GuestStatusCard(stringResource(R.string.wrist_needs_code), StatusTone.INFO)
                } else {
                    WristNumberField(onSubmit = onWristNumberSubmitted, modifier = Modifier.fillMaxWidth(), identity = ui.identity, initial = myName)
                }
            }
            if (bottom != null) Spacer(Modifier.height(with(LocalDensity.current) { bottomReserve.toDp() }))
        }
        if (bottom != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight / 2)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .onSizeChanged { bottomReserve = maxOf(bottomReserve, it.height) },
            ) { bottom() }
        }
        }
    }
}
private val PRACTICE_GUIDE_SPACE = 200.dp

@Composable
private fun PublicAlertCard(alert: ShownPublicAlert) {
    Card(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.public_alert_from_team) + " · " + fairylight.sunken.dev.ui.team.clockTime(alert.atWall),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(alert.text, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.public_alert_footnote), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun stateText(phase: GuestPhase): Pair<Int, StatusTone>? = when (phase) {
    GuestPhase.IDLE -> null
    GuestPhase.SENT -> R.string.guest_state_sent to StatusTone.PROGRESS
    GuestPhase.RECEIVED -> R.string.guest_state_received to StatusTone.PROGRESS
    GuestPhase.COMING -> R.string.guest_state_coming to StatusTone.GOOD
}

@Composable
private fun ScanCodeCard(onScan: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.guest_scan_hint), style = MaterialTheme.typography.bodyLarge)
            FilledTonalButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.guest_scan_action)) }
        }
    }
}
