package fairylight.sunken.dev.ui.guest

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.theme.PracticeBannerContainer
import fairylight.sunken.dev.ui.theme.card
import fairylight.sunken.dev.ui.common.liveArea
import fairylight.sunken.dev.ui.theme.PracticeBannerContent

enum class StatusTone { PROGRESS, GOOD, WARNING, INFO, PRACTICE }

/** An action wider than this share of the card's content goes below the text, so the text is not squeezed. */
private const val STACK_ACTION_FROM_WIDTH_SHARE = 0.4f

/**
 * One status line: icon plus text, never color alone, announced when it changes. Inside a
 * [liveArea] the card is [inLiveArea]: its text is merged into that area's stop and announced by
 * it, its action stays its own.
 */
@Composable
fun GuestStatusCard(
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    inLiveArea: Boolean = false,
    /** A small action at the end of the card, e.g. "I'm okay now"; it never adds a card of its own. */
    action: (@Composable () -> Unit)? = null,
) {
    val (container, content, icon) = toneStyle(tone)
    val reducedMotion = LocalReducedMotion.current
    Card(
        // A new text of another length grows or shrinks the card smoothly instead of snapping.
        modifier = modifier.fillMaxWidth().then(if (reducedMotion) Modifier else Modifier.animateContentSize()).then(
            if (inLiveArea) {
                Modifier
            } else {
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            },
        ),
        shape = MaterialTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        if (action == null) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null)
                Text(text, style = MaterialTheme.typography.titleMedium)
            }
        } else {
            // A text button (40 dp) takes the room of the vertical padding, so the card keeps the height it has without one.
            ActionRow(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
                Icon(icon, contentDescription = null)
                Text(text, style = MaterialTheme.typography.titleMedium)
                Box { action() }
            }
        }
    }
}

/**
 * Icon, text and action in a row; the action goes below the text, at the end, when it is wider
 * than [STACK_ACTION_FROM_WIDTH_SHARE] of the row. Takes exactly the three children in that order.
 */
@Composable
private fun ActionRow(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = 12.dp.roundToPx()
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val icon = measurables[0].measure(loose)
        val action = measurables[2].measure(loose)
                val stacked = action.width > width * STACK_ACTION_FROM_WIDTH_SHARE
        val textRoom = if (stacked) width - icon.width - gap else width - icon.width - action.width - 2 * gap
        val text = measurables[1].measure(loose.copy(maxWidth = textRoom.coerceAtLeast(0)))
        val top = if (stacked) maxOf(icon.height, text.height) else maxOf(icon.height, text.height, action.height)
        layout(width, if (stacked) top + action.height else top) {
            icon.placeRelative(0, (top - icon.height) / 2)
            text.placeRelative(icon.width + gap, (top - text.height) / 2)
            if (stacked) action.placeRelative(width - action.width, top) else action.placeRelative(width - action.width, (top - action.height) / 2)
        }
    }
}

@Composable
internal fun toneStyle(tone: StatusTone): Triple<Color, Color, ImageVector> {
    val s = MaterialTheme.colorScheme
    return when (tone) {
        StatusTone.PROGRESS -> Triple(s.primaryContainer, s.onPrimaryContainer, Icons.AutoMirrored.Filled.Send)
        StatusTone.GOOD -> Triple(s.tertiaryContainer, s.onTertiaryContainer, Icons.Filled.CheckCircle)
        StatusTone.WARNING -> Triple(s.errorContainer, s.onErrorContainer, Icons.Filled.Warning)
        StatusTone.INFO -> Triple(s.surfaceContainerHigh, s.onSurface, Icons.Filled.Info)
        StatusTone.PRACTICE -> Triple(PracticeBannerContainer, PracticeBannerContent, Icons.Filled.Info)
    }
}
