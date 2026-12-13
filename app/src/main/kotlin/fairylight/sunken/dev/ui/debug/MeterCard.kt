package fairylight.sunken.dev.ui.debug

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.ble.Trend
import fairylight.sunken.dev.R

/** Warmer/colder: a trend, never a distance (plan: Finding the person). Icon, words and a haptic tick. */
@Composable
fun MeterCard(trend: Trend, rssi: Int?, modifier: Modifier = Modifier) {
    val view = LocalView.current
    LaunchedEffect(trend) {
        if (trend == Trend.WARMER || trend == Trend.COLDER) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
    val (icon, text) = when (trend) {
        Trend.WARMER -> Icons.Filled.KeyboardArrowUp to R.string.meter_warmer
        Trend.COLDER -> Icons.Filled.KeyboardArrowDown to R.string.meter_colder
        Trend.STEADY -> Icons.Filled.MoreVert to R.string.meter_steady
        Trend.LOST -> Icons.Filled.Close to R.string.meter_lost
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Icon(icon, contentDescription = null)
                Text(stringResource(text), style = MaterialTheme.typography.titleLarge)
            }
            if (rssi != null) Text(stringResource(R.string.meter_signal, rssi), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
