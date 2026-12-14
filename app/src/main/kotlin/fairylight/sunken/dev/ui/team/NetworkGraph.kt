package fairylight.sunken.dev.ui.team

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
internal data class GraphEdge(val a: Long, val b: Long, val rssi: Int)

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
 * The network as a picture (spec: network view): devices on a circle, beacons and team phones
 * in different colours, links coloured by signal, silent devices ringed in red. The list above
 * holds the same facts in words for screen readers.
 */
@Composable
fun NetworkGraph(event: EventInfo, devices: List<NetworkDevice>, wallNow: Long, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = scheme.onSurface)
    val edges = graphEdges(devices)
    val description = pluralStringResource(R.plurals.network_graph, edges.size, devices.size, edges.size)
    val ordered = devices.sortedWith(compareBy<NetworkDevice> { it.role != TeamMessage.DeviceRole.ANCHOR }.thenBy { it.member })
    val labels = ordered.associate { it.member to label(event, it) }
    Canvas(modifier.fillMaxWidth().height(320.dp).semantics { contentDescription = description }) {
        if (ordered.isEmpty()) return@Canvas
        val center = Offset(size.width / 2, size.height / 2)
        val radius = minOf(size.width, size.height) / 2 - 48.dp.toPx()
        val positions = ordered.mapIndexed { i, d ->
            val angle = if (ordered.size == 1) 0.0 else 2 * PI * i / ordered.size - PI / 2
            d.member to if (ordered.size == 1) center else Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat())
        }.toMap()
        edges.forEach { edge ->
            val from = positions[edge.a] ?: return@forEach
            val to = positions[edge.b] ?: return@forEach
            val color = when {
                edge.rssi >= -65 -> scheme.tertiary
                edge.rssi >= -80 -> scheme.secondary
                else -> scheme.error
            }
            drawLine(color, from, to, strokeWidth = if (edge.rssi >= -65) 4.dp.toPx() else 2.dp.toPx())
        }
        ordered.forEach { d ->
            val at = positions.getValue(d.member)
            val fill = if (d.role == TeamMessage.DeviceRole.ANCHOR) scheme.primary else scheme.secondaryContainer
            drawCircle(fill, radius = 12.dp.toPx(), center = at)
            if (wallNow - d.atWall > SILENT_AFTER_MILLIS) drawCircle(scheme.error, radius = 16.dp.toPx(), center = at, style = Stroke(3.dp.toPx()))
            val text = measurer.measure(
                labels.getValue(d.member),
                style = labelStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = 96.dp.roundToPx()),
            )
            val below = at.y + 18.dp.toPx()
            drawText(text, topLeft = Offset((at.x - text.size.width / 2).coerceIn(0f, size.width - text.size.width), minOf(below, size.height - text.size.height)))
        }
    }
}

