package fairylight.sunken.dev.ui.team

import fairylight.sunken.dev.ui.theme.FireflyLight
import fairylight.sunken.dev.ui.theme.card
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import fairylight.core.event.EventInfo
import fairylight.core.team.NetworkDevice
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A link between two devices as drawn: the stronger direction counts. */
internal data class GraphEdge(val a: Long, val b: Long, val rssi: Int) {
    /** A link to a silent device is assumed broken: nothing confirms it still works. */
    fun brokenBy(silent: Set<Long>): Boolean = a in silent || b in silent
}

/** Each pair of devices once, with the best signal either of them reported for the other. */
internal fun graphEdges(devices: List<NetworkDevice>): List<GraphEdge> {
    val known = devices.map { it.member }.toSet()
    val best = HashMap<Pair<Long, Long>, Int>()
    devices.forEach { d ->
        d.heard.forEach { link ->
            val other = link.member ?: return@forEach
            if (other == d.member || other !in known) return@forEach
            val key = if (d.member < other) d.member to other else other to d.member
            best[key] = maxOf(best[key] ?: Int.MIN_VALUE, link.rssi)
        }
    }
    return best.map { (pair, rssi) -> GraphEdge(pair.first, pair.second, rssi) }
}

/**
 * The network as a picture (spec: network view): devices on a ring over a soft radar backdrop,
 * beacons and team phones in different colours, links curved and coloured by signal (weak ones
 * dashed), silent devices ringed with a dashed red line, names on small pills, and a legend
 * below. The list above holds the same facts in words for screen readers.
 */
@Composable
fun NetworkGraph(event: EventInfo, devices: List<NetworkDevice>, wallNow: Long, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurface)
    val edges = remember(devices) { graphEdges(devices) }
    val description = stringResource(
        R.string.network_graph,
        pluralStringResource(R.plurals.network_graph_devices, devices.size, devices.size),
        pluralStringResource(R.plurals.network_graph_links, edges.size, edges.size),
    )
    val ordered = remember(devices) { devices.sortedWith(compareBy<NetworkDevice> { it.role != TeamMessage.DeviceRole.ANCHOR }.thenBy { it.member }) }
    val resources = androidx.compose.ui.platform.LocalResources.current
    val labels = ordered.associate { it.member to graphLabel(event, it) { percent -> resources.getString(R.string.battery_percent, percent) } }
    val silent = silentMembers(devices, wallNow, event)
    Surface(shape = MaterialTheme.shapes.card, color = scheme.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Canvas(Modifier.fillMaxWidth().height(320.dp).semantics { contentDescription = description }) {
                if (ordered.isEmpty()) return@Canvas
                val center = Offset(size.width / 2, size.height / 2)
                val radius = minOf(size.width, size.height) / 2 - 44.dp.toPx()
                // Radar backdrop: a soft glow and faint rings, so the ring of devices reads as a map.
                drawCircle(Brush.radialGradient(listOf(scheme.primary.copy(alpha = 0.10f), Color.Transparent), center, radius * 1.3f), radius * 1.3f, center)
                listOf(0.35f, 0.7f, 1f).forEach { f ->
                    drawCircle(scheme.outlineVariant.copy(alpha = 0.35f), radius * f, center, style = Stroke(1.dp.toPx()))
                }
                val positions = ordered.mapIndexed { i, d ->
                    val angle = if (ordered.size == 1) 0.0 else 2 * PI * i / ordered.size - PI / 2
                    d.member to if (ordered.size == 1) center else Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat())
                }.toMap()
                edges.forEach { edge ->
                    val from = positions[edge.a] ?: return@forEach
                    val to = positions[edge.b] ?: return@forEach
                    val broken = edge.brokenBy(silent)
                    val strength = signalOf(edge.rssi)
                    val color = when {
                        broken -> scheme.outline
                        strength == Signal.STRONG -> scheme.tertiary
                        strength == Signal.OKAY -> scheme.secondary
                        else -> scheme.error
                    }
                    // Bend each link a little towards the middle, so links between neighbours stay apart.
                    val mid = Offset((from.x + to.x) / 2, (from.y + to.y) / 2)
                    val control = mid + (center - mid) * 0.25f
                    val path = Path().apply {
                        moveTo(from.x, from.y)
                        quadraticTo(control.x, control.y, to.x, to.y)
                    }
                    if (broken) {
                        // Assumed broken: a faint, finely dotted line cut by a red cross in the middle.
                        drawPath(path, color.copy(alpha = 0.5f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx()))))
                        // The middle of the curve: halfway between the chord's midpoint and the control point.
                        val cut = mid * 0.5f + control * 0.5f
                        val arm = 5.dp.toPx()
                        drawCircle(scheme.surfaceContainerLow, arm * 1.6f, cut)
                        drawLine(scheme.error, cut + Offset(-arm, -arm), cut + Offset(arm, arm), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(scheme.error, cut + Offset(-arm, arm), cut + Offset(arm, -arm), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                        return@forEach
                    }
                    drawPath(
                        path,
                        color.copy(alpha = 0.85f),
                        style = Stroke(
                            width = if (strength == Signal.STRONG) 3.dp.toPx() else 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = if (strength == Signal.WEAK) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) else null,
                        ),
                    )
                }
                val connected = edges.filterNot { it.brokenBy(silent) }.flatMap { listOf(it.a, it.b) }.toSet()
                ordered.forEach { d ->
                    val at = positions.getValue(d.member)
                    val beacon = d.role == TeamMessage.DeviceRole.ANCHOR
                    val gone = d.member in silent
                    // A silent device is greyed out, without glow, ringed by a dashed outline.
                    val fill = when {
                        gone -> scheme.outline
                        beacon -> scheme.primary
                        else -> FireflyLight
                    }
                    val alpha = if (gone) 0.5f else if (d.member in connected || ordered.size == 1) 1f else 0.55f
                    if (!gone) drawCircle(Brush.radialGradient(listOf(fill.copy(alpha = 0.35f * alpha), Color.Transparent), at, 22.dp.toPx()), 22.dp.toPx(), at)
                    drawCircle(fill.copy(alpha = alpha), 11.dp.toPx(), at)
                    drawCircle(scheme.surface, 11.dp.toPx(), at, style = Stroke(2.dp.toPx()))
                    if (beacon) drawCircle((if (gone) scheme.surface else scheme.onPrimary), 4.dp.toPx(), at)
                    if (gone) {
                        drawCircle(scheme.outline, 17.dp.toPx(), at, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                    }
                    val text = measurer.measure(
                        labels.getValue(d.member),
                        style = labelStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = 96.dp.roundToPx()),
                    )
                    val padX = 6.dp.toPx()
                    val padY = 2.dp.toPx()
                    val pillW = text.size.width + 2 * padX
                    val pillH = text.size.height + 2 * padY
                    val left = (at.x - pillW / 2).coerceIn(0f, size.width - pillW)
                    val top = minOf(at.y + 20.dp.toPx(), size.height - pillH)
                    drawRoundRect(scheme.surfaceContainerHighest, Offset(left, top), Size(pillW, pillH), CornerRadius(pillH / 2))
                    drawText(text, topLeft = Offset(left + padX, top + padY), alpha = if (d.member in silent) 0.5f else 1f)
                }
            }
            GraphLegend()
        }
    }
}

private enum class Signal { STRONG, OKAY, WEAK }

private fun signalOf(rssi: Int) = when {
    rssi >= -65 -> Signal.STRONG
    rssi >= -80 -> Signal.OKAY
    else -> Signal.WEAK
}

/** What the colours mean; decorative for screen readers, which get the list above. */
@Composable
private fun GraphLegend() {
    val scheme = MaterialTheme.colorScheme
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
    ) {
        LegendItem(stringResource(R.string.network_role_beacon)) { drawCircle(scheme.primary, size.minDimension / 2) }
        LegendItem(stringResource(R.string.network_role_team)) { drawCircle(FireflyLight, size.minDimension / 2) }
        listOf(
            Triple(R.string.network_signal_strong, scheme.tertiary, false),
            Triple(R.string.network_signal_ok, scheme.secondary, false),
            Triple(R.string.network_signal_weak, scheme.error, true),
        ).forEach { (label, color, dashed) ->
            LegendItem(stringResource(label)) {
                drawLine(
                    color,
                    Offset(0f, size.height / 2),
                    Offset(size.width, size.height / 2),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null,
                )
            }
        }
        LegendItem(stringResource(R.string.network_legend_silent)) {
            drawCircle(scheme.outline.copy(alpha = 0.5f), size.minDimension / 2)
        }
        LegendItem(stringResource(R.string.network_legend_broken)) {
            val mid = Offset(size.width / 2, size.height / 2)
            val arm = size.height / 3
            drawLine(scheme.outline.copy(alpha = 0.5f), Offset(0f, mid.y), Offset(size.width, mid.y), strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.5.dp.toPx(), 2.dp.toPx())))
            drawLine(scheme.error, mid + Offset(-arm, -arm), mid + Offset(arm, arm), strokeWidth = 1.5.dp.toPx())
            drawLine(scheme.error, mid + Offset(-arm, arm), mid + Offset(arm, -arm), strokeWidth = 1.5.dp.toPx())
        }
    }
}

@Composable
private fun LegendItem(text: String, mark: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.size(width = 14.dp, height = 10.dp), onDraw = mark)
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

