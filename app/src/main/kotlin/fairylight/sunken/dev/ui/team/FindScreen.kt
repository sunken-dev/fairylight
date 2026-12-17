package fairylight.sunken.dev.ui.team

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import fairylight.sunken.dev.haptics.TrendHaptics
import fairylight.sunken.dev.ui.theme.inactiveIndicator
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.ble.Trend
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.theme.LocalReducedMotion

/**
 * Warmer/colder towards the phone that called (spec: Finding the person): a ring that fills as
 * the signal gets stronger, the trend in large words, and the zone as the fallback. A trend,
 * never a distance. Every part keeps its place, so nothing moves while the values change.
 */
@Composable
fun FindScreen(trend: Trend, signal: Int?, zone: String?, onBack: () -> Unit, guessing: Boolean = false) {
    val context = LocalContext.current
    val haptics = remember(context) { TrendHaptics(context.applicationContext) }
    LaunchedEffect(trend) {
        when (trend) {
            Trend.WARMER -> haptics.warmer()
            Trend.COLDER -> haptics.colder()
            else -> Unit
        }
    }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.find_title),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        ) {
            ProximityRing(trend, signal, Modifier.widthIn(max = 320.dp).fillMaxWidth())
            ZoneChip(zone)
            // Reserved lines: the hint changes with the trend, the layout does not.
            Column(Modifier.fillMaxWidth().heightIn(min = 96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (trend == Trend.LOST) {
                        if (zone != null) stringResource(R.string.find_lost_zone, zone) else stringResource(R.string.find_lost)
                    } else {
                        stringResource(R.string.find_hint)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                if (guessing) {
                    Text(stringResource(R.string.find_guessing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** 0 when out of range or very weak, 1 when right next to it. */
internal fun closeness(signal: Int?): Float = if (signal == null) 0f else ((signal - WEAK_DBM).toFloat() / (STRONG_DBM - WEAK_DBM)).coerceIn(0.05f, 1f)

private const val WEAK_DBM = -100
private const val STRONG_DBM = -45

@Composable
private fun ProximityRing(trend: Trend, signal: Int?, modifier: Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val scheme = MaterialTheme.colorScheme
    val target = when (trend) {
        Trend.WARMER -> scheme.tertiary
        Trend.COLDER -> fairylight.sunken.dev.ui.theme.ColderBlue
        Trend.STEADY -> scheme.primary
        Trend.LOST -> scheme.outline
    }
    val color by animateColorAsState(target, if (reducedMotion) tween(0) else tween(400), label = "ring colour")
    val fill by animateFloatAsState(closeness(signal), if (reducedMotion) tween(0) else tween(600), label = "ring fill")
    val track = scheme.inactiveIndicator
    val (icon, word) = when (trend) {
        Trend.WARMER -> Icons.Filled.KeyboardArrowUp to R.string.find_warmer
        Trend.COLDER -> Icons.Filled.KeyboardArrowDown to R.string.find_colder
        Trend.STEADY -> ImageVector.vectorResource(R.drawable.ic_steady) to R.string.find_steady
        Trend.LOST -> Icons.Filled.Search to R.string.find_not_heard
    }
    val percent = (closeness(signal) * 100).toInt()
    val ringDescription = stringResource(R.string.find_closeness, percent)
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { if (signal != null) contentDescription = ringDescription }) {
            val stroke = size.minDimension * 0.08f
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            // A soft halo that grows with the signal, so closeness is visible at a glance.
            drawCircle(color.copy(alpha = 0.10f + 0.20f * fill), radius = size.minDimension / 2 * (0.55f + 0.25f * fill))
            drawArc(track, startAngle = 135f, sweepAngle = 270f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(color, startAngle = 135f, sweepAngle = 270f * fill, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(56.dp))
            Text(stringResource(word), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ZoneChip(zone: String?) {
    // Always laid out, so the screen does not shift when the zone becomes known.
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (zone != null) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            if (zone != null) {
                Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(zone, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}
