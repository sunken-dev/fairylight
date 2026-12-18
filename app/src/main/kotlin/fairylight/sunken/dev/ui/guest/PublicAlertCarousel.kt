package fairylight.sunken.dev.ui.guest

import fairylight.sunken.dev.ui.theme.inactiveIndicator
import fairylight.sunken.dev.ui.theme.card
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import fairylight.core.ShownPublicAlert
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.team.clockTime
import fairylight.sunken.dev.ui.team.KindBadge
import fairylight.sunken.dev.ui.team.TabularNumbers
import fairylight.sunken.dev.ui.team.feedCardBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.res.painterResource
import fairylight.sunken.dev.ui.theme.LocalReducedMotion

/**
 * Messages from the team on the guest home: the newest in one line, so it stays in view under the
 * firefly on small phones, also during a call; a tap opens every message in full
 * ([PublicAlertCarousel]) and a tap on a card closes them again.
 */
@Composable
fun PublicAlerts(alerts: List<ShownPublicAlert>, modifier: Modifier = Modifier) {
    if (alerts.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) PublicAlertCarousel(alerts, modifier, onClose = { open = false }) else PublicAlertLine(alerts, onOpen = { open = true }, modifier)
}

/** The newest message in one line, how many more there are, and a tap to see them all. */
@Composable
private fun PublicAlertLine(alerts: List<ShownPublicAlert>, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val openLabel = pluralStringResource(R.plurals.public_alerts_open, alerts.size, alerts.size)
    val position = stringResource(R.string.public_alert_position, 1, alerts.size)
    Card(
        modifier = modifier.fillMaxWidth()
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                if (alerts.size > 1) stateDescription = position
            }
            .clip(MaterialTheme.shapes.card)
            .clickable(onClickLabel = openLabel, onClick = onOpen),
        shape = MaterialTheme.shapes.card,
        border = feedCardBorder(urgent = true),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_kind_public), contentDescription = null)
            // Screen readers get the whole message.
            Text(alerts.first().text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
            if (alerts.size > 1) {
                Text(stringResource(R.string.public_alerts_more, alerts.size - 1), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp).clearAndSetSemantics {})
            }
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

/**
 * Messages from the team, newest first, as a swipeable row of cards. Every card shows its whole
 * message; the row is as tall as the longest card, so swiping never moves the screen. [onClose]:
 * a tap on a card closes them, and each card ends in an up arrow to say so.
 */
@Composable
fun PublicAlertCarousel(alerts: List<ShownPublicAlert>, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
    if (alerts.isEmpty()) return
    val pager = rememberPagerState { alerts.size }
    val reducedMotion = LocalReducedMotion.current
    // Read by the pager when the page count changes, before its own content is composed again.
    val shown by rememberUpdatedState(alerts)
    val newest = alerts.first().id
    // A new message is shown at once, wherever the guest had swiped to.
    LaunchedEffect(newest) { if (reducedMotion) pager.scrollToPage(0) else pager.animateScrollToPage(0) }
    val tallestCard = remember(alerts) { TallestCard() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
            val loose = constraints.copy(minHeight = 0)
            // Every card measured (never drawn or read out) once per list, width and text size: the row takes the tallest.
            val tallest = tallestCard.height(constraints.maxWidth, density, fontScale) {
                alerts.indices.maxOf { i ->
                    subcompose("measure-${alerts[i].id.value}") {
                        Box(Modifier.clearAndSetSemantics {}) { PublicAlertCard(alerts[i], i, alerts.size, live = false, onClose = onClose) }
                    }.maxOf { it.measure(loose).height }
                }
            }
            val row = subcompose("pager") {
                HorizontalPager(
                    state = pager,
                    key = { shown[it].id.value },
                    pageSpacing = 12.dp,
                    modifier = Modifier.fillMaxWidth().height(tallest.toDp()),
                ) { page -> PublicAlertCard(shown[page], page, shown.size, live = page == 0, modifier = Modifier.fillMaxSize(), onClose = onClose) }
            }.map { it.measure(loose) }
            layout(constraints.maxWidth, row.maxOf { it.height }) { row.forEach { it.place(0, 0) } }
        }
        PagePosition(pager, alerts.size)
    }
}

/** The height of the tallest card, measured again only when the room for it or the text size changes. */
private class TallestCard {
    private var measuredFor: Triple<Int, Float, Float>? = null
    private var height = 0

    fun height(width: Int, density: Float, fontScale: Float, measure: () -> Int): Int {
        val room = Triple(width, density, fontScale)
        if (room != measuredFor) {
            height = measure()
            measuredFor = room
        }
        return height
    }
}

/** Reads the current page on its own, so swiping does not recompose (and re-measure) the cards. */
@Composable
private fun PagePosition(pager: PagerState, count: Int) {
    if (count > MAX_DOTS) {
        Text(
            "${pager.currentPage + 1} / $count",
            style = MaterialTheme.typography.labelLarge.merge(TextStyle(fontFeatureSettings = "tnum")),
            modifier = Modifier.height(20.dp),
        )
    } else if (count > 1) {
        PageDots(count, pager.currentPage)
    }
}

/** Styled like an urgent card in the team's alert list: icon, the whole message with the time at its end. */
@Composable
private fun PublicAlertCard(alert: ShownPublicAlert, index: Int, count: Int, live: Boolean, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
    val position = stringResource(R.string.public_alert_position, index + 1, count)
    val closeLabel = stringResource(R.string.public_alerts_close)
    Card(
        modifier = modifier.semantics(mergeDescendants = true) {
            if (live) liveRegion = LiveRegionMode.Polite
            // The position is extra state: the text itself stays what TalkBack reads.
            if (count > 1) stateDescription = position
        }.then(if (onClose != null) Modifier.clip(MaterialTheme.shapes.card).clickable(onClickLabel = closeLabel, onClick = onClose) else Modifier),
        shape = MaterialTheme.shapes.card,
        border = feedCardBorder(urgent = true),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            KindBadge(painterResource(R.drawable.ic_kind_public), urgent = true)
            Text(alert.text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 12.dp))
            Text(clockTime(alert.atWall), style = MaterialTheme.typography.labelMedium.merge(TabularNumbers), modifier = Modifier.padding(start = 8.dp, top = 2.dp))
            if (onClose != null) Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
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
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.inactiveIndicator,
                label = "dot",
            )
            Box(Modifier.size(if (selected) 8.dp else 6.dp).background(color, CircleShape))
        }
    }
}

private const val MAX_DOTS = 8
