package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.team.BatteryLevel

/** Below this a battery that is not charging is shown as low. */
internal const val LOW_BATTERY_PERCENT = 20

/** A small battery with its level, red when low; read as "Battery low, 15 %". */
@Composable
internal fun BatteryBadge(level: BatteryLevel, modifier: Modifier = Modifier) {
    val low = !level.charging && level.percent < LOW_BATTERY_PERCENT
    val color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val description = when {
        level.charging -> stringResource(R.string.battery_description_charging, level.percent)
        low -> stringResource(R.string.battery_description_low, level.percent)
        else -> stringResource(R.string.battery_description, level.percent)
    }
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BatteryIcon(level.percent, color)
        Text(
            stringResource(if (level.charging) R.string.battery_percent_charging else R.string.battery_percent, level.percent),
            style = MaterialTheme.typography.bodySmall.merge(TabularNumbers),
            color = color,
            maxLines = 1,
        )
    }
}

/** An outlined battery filled to [percent]. */
@Composable
private fun BatteryIcon(percent: Int, color: Color) {
    Canvas(Modifier.size(width = 18.dp, height = 10.dp)) {
        val stroke = 1.5.dp.toPx()
        val nub = 2.dp.toPx()
        val body = Size(size.width - nub, size.height)
        drawRoundRect(color, topLeft = Offset(stroke / 2, stroke / 2), size = Size(body.width - stroke, body.height - stroke), cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(stroke))
        drawRect(color, topLeft = Offset(body.width, size.height * 0.3f), size = Size(nub, size.height * 0.4f))
        val inset = stroke * 1.5f
        drawRect(color, topLeft = Offset(inset, inset), size = Size((body.width - 2 * inset) * percent.coerceIn(0, 100) / 100f, body.height - 2 * inset))
    }
}
