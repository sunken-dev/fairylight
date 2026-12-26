package fairylight.sunken.dev.ui.guest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.guest.GuestStatus
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.ui.common.liveArea
import fairylight.sunken.dev.ui.theme.card

internal const val HOLD_CAPTION_TAG = "holdCaption"

/** Up to this text size the firefly keeps room for the tallest status; above, that room would leave it too small. */
private const val KEEPS_ROOM_UP_TO_FONT_SCALE = 1.3f

/** What stands under the firefly held upright: how to alert, or in its place how the alert is going. */
@Composable
internal fun HoldOrStatus(status: GuestStatus?, canAlertAgain: Boolean, helpPoint: String?, prefix: String?) {
    val all = usualStatuses + if (LocalDensity.current.fontScale <= KEEPS_ROOM_UP_TO_FONT_SCALE) lateStatuses else emptyList()
    RoomForAll(
        modifier = Modifier.statusArea(status, prefix),
        shown = {
            if (status == null) HoldInstruction(MaterialTheme.typography.headlineSmall) else StatusAndAgain(status, canAlertAgain, helpPoint)
        },
        others = {
            HoldInstruction(MaterialTheme.typography.headlineSmall)
            all.forEach { StatusAndAgain(it, canAlertAgain = it.goForHelp || it.text == R.string.guest_state_resolved, helpPoint) }
        },
    )
}

/** What stands under the firefly held sideways, where the status is beside it: only how to alert, while that works. */
@Composable
internal fun HoldCaption(status: GuestStatus?, canAlertAgain: Boolean) {
    RoomForAll(
        shown = {
            if (status == null) HoldInstruction(MaterialTheme.typography.titleMedium) else if (canAlertAgain) AlertAgain()
        },
        others = {
            HoldInstruction(MaterialTheme.typography.titleMedium)
            AlertAgain()
        },
    )
}

/** The status on its own, held sideways; always composed, so also the first one is announced. */
@Composable
internal fun StatusBeside(status: GuestStatus?, helpPoint: String?, prefix: String?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().statusArea(status, prefix)) {
        if (status != null) StatusCard(status, helpPoint, verticalPadding = 8.dp)
    }
}

private fun Modifier.statusArea(status: GuestStatus?, prefix: String?): Modifier {
    val atOnce = status?.tone == StatusTone.GOOD || status?.tone == StatusTone.WARNING
    return liveArea(if (atOnce) LiveRegionMode.Assertive else LiveRegionMode.Polite, prefix = prefix.takeIf { status != null })
}

/** Shows [shown] at the top of the room the tallest of [others] needs; those are only measured, never drawn or read out. */
@Composable
internal fun RoomForAll(shown: @Composable () -> Unit, others: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Layout(contents = listOf(shown, { Box(Modifier.clearAndSetSemantics {}) { others() } }), modifier = modifier.fillMaxWidth()) { (shownParts, otherParts), constraints ->
        val loose = constraints.copy(minHeight = 0)
        val placed = shownParts.map { it.measure(loose) }
        val height = maxOf(placed.maxOfOrNull { it.height } ?: 0, otherParts.single().measure(loose).height)
        layout(constraints.maxWidth, height) { placed.forEach { it.placeRelative(0, 0) } }
    }
}

/** For the eye only: the firefly's own label tells screen readers what it does. */
@Composable
private fun HoldInstruction(style: TextStyle) {
    Text(
        stringResource(R.string.bulb_label),
        style = style,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { testTag = HOLD_CAPTION_TAG },
    )
}

@Composable
internal fun AlertAgain() {
    Text(
        stringResource(R.string.bulb_again),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().testTag(HOLD_CAPTION_TAG),
    )
}

@Composable
private fun StatusAndAgain(status: GuestStatus, canAlertAgain: Boolean, helpPoint: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusCard(status, helpPoint)
        if (canAlertAgain) AlertAgain()
    }
}

/** One large message: what matters now, and under it, smaller, what belongs to it. */
@Composable
private fun StatusCard(status: GuestStatus, helpPoint: String?, verticalPadding: Dp = 12.dp) {
    val (container, content, icon) = toneStyle(status.tone)
    val reason = stringResource(status.text)
    val headline = if (status.goForHelp) goForHelp(helpPoint) else reason
    val detail = if (status.goForHelp) reason else status.detail?.let { stringResource(it) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        // As tall as with two lines also when there is only one, so all statuses look alike.
        val twoLines = with(LocalDensity.current) { (MaterialTheme.typography.titleLarge.lineHeight.toPx() + MaterialTheme.typography.bodyMedium.lineHeight.toPx()).toDp() }
        Row(Modifier.padding(horizontal = 16.dp, vertical = verticalPadding).heightIn(min = twoLines), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(headline, style = MaterialTheme.typography.titleLarge)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private val usualStatuses = listOf(GuestPhase.SENT, GuestPhase.RECEIVED, GuestPhase.COMING).mapNotNull { statusOf(it, late = false) }
private val lateStatuses = listOfNotNull(
    statusOf(GuestPhase.RESOLVED, late = false),
    statusOf(GuestPhase.SENT, late = true),
    statusOf(GuestPhase.SENT, late = false, unreachable = true),
    statusOf(GuestPhase.RECEIVED, late = true),
)

private fun statusOf(phase: GuestPhase, late: Boolean, unreachable: Boolean = false) = GuestStatus.of(
    SetupStep.READY,
    GuestAlertState(phase = phase, noPeersNearby = unreachable, showFallback = late),
)
