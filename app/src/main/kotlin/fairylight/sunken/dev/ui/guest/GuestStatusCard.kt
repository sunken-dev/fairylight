package fairylight.sunken.dev.ui.guest

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.theme.PracticeBannerContainer
import fairylight.sunken.dev.ui.theme.card
import fairylight.sunken.dev.ui.common.liveArea
import fairylight.sunken.dev.ui.theme.PracticeBannerContent

enum class StatusTone { PROGRESS, GOOD, WARNING, INFO, PRACTICE }

private const val STACK_ACTION_FROM_FONT_SCALE = 1.3f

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
        // With large text the action does not fit beside the status text, so it goes below it.
        val stacked = action != null && LocalDensity.current.fontScale > STACK_ACTION_FROM_FONT_SCALE
        Column(Modifier.padding(if (action != null) PaddingValues(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp) else PaddingValues(16.dp))) {
            Row(
                // A text button (40 dp) takes the room of the vertical padding, so the card keeps the height it has without one.
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null)
                Text(
                    text,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = if (action != null) Modifier.weight(1f) else Modifier,
                )
                if (!stacked) action?.invoke()
            }
            if (stacked) Box(Modifier.align(Alignment.End)) { action?.invoke() }
        }
    }
}

@Composable
private fun toneStyle(tone: StatusTone): Triple<Color, Color, ImageVector> {
    val s = MaterialTheme.colorScheme
    return when (tone) {
        StatusTone.PROGRESS -> Triple(s.primaryContainer, s.onPrimaryContainer, Icons.AutoMirrored.Filled.Send)
        StatusTone.GOOD -> Triple(s.tertiaryContainer, s.onTertiaryContainer, Icons.Filled.CheckCircle)
        StatusTone.WARNING -> Triple(s.errorContainer, s.onErrorContainer, Icons.Filled.Warning)
        StatusTone.INFO -> Triple(s.surfaceContainerHigh, s.onSurface, Icons.Filled.Info)
        StatusTone.PRACTICE -> Triple(PracticeBannerContainer, PracticeBannerContent, Icons.Filled.Info)
    }
}
