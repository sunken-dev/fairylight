package fairylight.sunken.dev.ui.guest

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fairylight.core.ShownPublicAlert
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.team.clockTime
import fairylight.sunken.dev.ui.theme.LocalReducedMotion

/**
 * Messages from the team, newest first, as a swipeable row of cards. The row has one fixed
 * height (it follows the font size, not the text), so new or longer messages never move the
 * screen; long texts open in full on tap.
 */
@Composable
fun PublicAlertCarousel(alerts: List<ShownPublicAlert>, modifier: Modifier = Modifier) {
    if (alerts.isEmpty()) return
    val pager = rememberPagerState { alerts.size }
    val reducedMotion = LocalReducedMotion.current
    val newest = alerts.first().id
    var reading by rememberSaveable { mutableStateOf<Long?>(null) }
    // A new message is shown at once, wherever the guest had swiped to.
    LaunchedEffect(newest) { if (reducedMotion) pager.scrollToPage(0) else pager.animateScrollToPage(0) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pager,
            key = { alerts[it].id.value },
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth().height(cardHeight()),
        ) { page ->
            val alert = alerts[page]
            PublicAlertCard(alert, page, alerts.size, onOpen = { reading = alert.id.value }, live = page == 0)
        }
        if (alerts.size > MAX_DOTS) {
            Text(
                "${pager.currentPage + 1} / ${alerts.size}",
                style = MaterialTheme.typography.labelLarge.merge(TextStyle(fontFeatureSettings = "tnum")),
                modifier = Modifier.height(20.dp),
            )
        } else if (alerts.size > 1) {
            PageDots(alerts.size, pager.currentPage)
        }
    }
    reading?.let { id ->
        val alert = alerts.firstOrNull { it.id.value == id }
        if (alert == null) {
            reading = null
        } else {
            AlertDialog(
                onDismissRequest = { reading = null },
                title = { Text(stringResource(R.string.public_alert_from_team)) },
                text = { Text(alert.text, style = MaterialTheme.typography.bodyLarge) },
                confirmButton = { TextButton(onClick = { reading = null }) { Text(stringResource(R.string.action_close)) } },
            )
        }
    }
}

private const val TEXT_LINES = 3

@Composable
private fun cardHeight(): Dp {
    val type = MaterialTheme.typography
    return with(LocalDensity.current) { type.labelLarge.lineHeight.toDp() + type.titleMedium.lineHeight.toDp() * TEXT_LINES } + 16.dp * 2 + 6.dp
}

@Composable
private fun PublicAlertCard(alert: ShownPublicAlert, index: Int, count: Int, onOpen: () -> Unit, live: Boolean) {
    val position = stringResource(R.string.public_alert_position, index + 1, count)
    val readAll = stringResource(R.string.public_alert_read_all)
    Card(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClickLabel = readAll, onClick = onOpen)
            .semantics(mergeDescendants = true) {
                if (live) liveRegion = LiveRegionMode.Polite
                // The position is extra state: the text itself stays what TalkBack reads.
                if (count > 1) stateDescription = position
            },
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.public_alert_from_team) + " · " + clockTime(alert.atWall),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(alert.text, style = MaterialTheme.typography.titleMedium, maxLines = TEXT_LINES, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(8.dp).clearAndSetSemantics {},
    ) {
        repeat(count) { index ->
            val selected = index == current
            val color by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                label = "dot",
            )
            Box(Modifier.size(if (selected) 8.dp else 6.dp).background(color, CircleShape))
        }
    }
}

private const val MAX_DOTS = 8
