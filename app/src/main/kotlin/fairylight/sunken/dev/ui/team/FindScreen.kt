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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.ble.Trend
import fairylight.core.find.Distance
import fairylight.core.find.SweepResult
import fairylight.core.find.relativeBearing
import fairylight.sunken.dev.R
import fairylight.sunken.dev.find.UwbState
import fairylight.sunken.dev.haptics.TrendHaptics
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import fairylight.sunken.dev.ui.theme.inactiveIndicator
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Warmer/colder towards the phone that called (spec: Finding the person): a ring that fills as
 * the signal gets stronger, the trend in large words, the distance in words and the zone as the
 * fallback. After one slow turn on the spot ([sweep]) an arrow inside the ring points the way,
 * [arrowDegrees] relative to where this phone points, faded when the sweep found only a rough
 * direction; without a fresh direction there is no arrow. While [uwb] ranges, its metres replace
 * the distance words and its angle the sweep's arrow; [holdUpright] asks to hold the phone
 * upright in portrait for that angle. Every part keeps its place, so nothing moves while the values change.
 */
@Composable
fun FindScreen(
    trend: Trend,
    signal: Int?,
    zone: String?,
    onBack: () -> Unit,
    guessing: Boolean = false,
    distance: Distance? = null,
    sweep: SweepState = SweepState.Idle,
    sweepStale: Boolean = false,
    arrowDegrees: Float? = null,
    calibrate: Boolean = false,
    uwb: UwbState? = null,
    holdUpright: Boolean = false,
    onFindDirection: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = remember(context) { TrendHaptics(context.applicationContext) }
    LaunchedEffect(trend) {
        when (trend) {
            Trend.WARMER -> haptics.warmer()
            Trend.COLDER -> haptics.colder()
            else -> Unit
        }
    }
    val ranging = uwb as? UwbState.Ranging
    val uwbDegrees = ranging?.azimuthDegrees
    val arrow = uwbDegrees ?: arrowDegrees.takeUnless { sweepStale }
    val rough = uwbDegrees == null && sweep is SweepState.Done && sweep.result is SweepResult.Direction && !sweep.result.clear
    // Only an arrow that is sure of the way is felt.
    val onTarget = rememberPointsTheWay(arrow.takeUnless { rough })
    LaunchedEffect(onTarget) { if (onTarget) haptics.onTarget() }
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
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            ProximityRing(trend, signal, arrow, rough, Modifier.widthIn(max = 260.dp).fillMaxWidth())
            ZoneChip(zone)
            // Reserved lines: the hint changes with the trend, the layout does not.
            Column(Modifier.fillMaxWidth().heightIn(min = 72.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            UwbNote(busy = uwb == UwbState.Busy, holdUpright = holdUpright)
            DistanceWord(distance, ranging?.metres)
            DirectionPanel(sweep, sweepStale, arrowDegrees, uwbDegrees, calibrate, onFindDirection)
        }
    }
}

/** On the drawn arrow: true while it is faded for a rough sweep. */
internal val ArrowRough = SemanticsPropertyKey<Boolean>("ArrowRough")
private var SemanticsPropertyReceiver.arrowRough by ArrowRough

private const val ON_TARGET_DEGREES = 15f

/** How far past a border the arrow must be before its word or its tick changes. */
private const val HYSTERESIS_DEGREES = 6f

/** Where the phone is, relative to where this phone points; the borders are the edges of each word. */
internal enum class WayInWords(val text: Int) {
    AHEAD(R.string.find_way_ahead),
    SLIGHT_LEFT(R.string.find_way_slight_left),
    SLIGHT_RIGHT(R.string.find_way_slight_right),
    LEFT(R.string.find_way_left),
    RIGHT(R.string.find_way_right),
    BEHIND(R.string.find_way_behind),
}

internal fun wayInWords(relativeDegrees: Float): WayInWords {
    val side = abs(relativeDegrees)
    val right = relativeDegrees > 0
    return when {
        side <= 20f -> WayInWords.AHEAD
        side <= 60f -> if (right) WayInWords.SLIGHT_RIGHT else WayInWords.SLIGHT_LEFT
        side <= 135f -> if (right) WayInWords.RIGHT else WayInWords.LEFT
        else -> WayInWords.BEHIND
    }
}

/**
 * The word for [relativeDegrees] when [shown] is said already: [shown] stays until the angle is
 * more than [HYSTERESIS_DEGREES] past its edges, so an arrow wobbling at a border is said once.
 */
internal fun wayInWords(relativeDegrees: Float, shown: WayInWords?): WayInWords {
    val plain = wayInWords(relativeDegrees)
    if (shown == null || plain == shown) return plain
    val nearShown = wayInWords(relativeDegrees - HYSTERESIS_DEGREES) == shown || wayInWords(relativeDegrees + HYSTERESIS_DEGREES) == shown
    return if (nearShown) shown else plain
}

/**
 * Whether the arrow points the way, given whether it did ([pointed]): from within
 * [ON_TARGET_DEGREES] until it is more than [HYSTERESIS_DEGREES] past that; unchanged while
 * there is no arrow.
 */
internal fun pointsTheWay(relativeDegrees: Float?, pointed: Boolean): Boolean = when {
    relativeDegrees == null -> pointed
    abs(relativeDegrees) <= ON_TARGET_DEGREES -> true
    abs(relativeDegrees) > ON_TARGET_DEGREES + HYSTERESIS_DEGREES -> false
    else -> pointed
}

@Composable
private fun rememberPointsTheWay(relativeDegrees: Float?): Boolean {
    val pointed = remember { booleanArrayOf(false) }
    val now = pointsTheWay(relativeDegrees, pointed[0])
    SideEffect { pointed[0] = now }
    return now
}

/** The calibration prompt while turning, or after a sweep whose arrow is not shown, also when only the compass keeps it away. */
internal fun asksToCalibrate(calibrate: Boolean, sweep: SweepState, arrowShown: Boolean): Boolean = calibrate && when (sweep) {
    SweepState.Idle -> false
    is SweepState.Sweeping -> true
    is SweepState.Done -> !arrowShown
}

/**
 * The turned angle of the arrow, animated. It is continued past 180 degrees instead of wrapping,
 * so crossing north never spins the arrow the long way round; the last angle is kept while there
 * is no [target].
 */
@Composable
internal fun rememberArrowAngle(target: Float?): State<Float> {
    val reducedMotion = LocalReducedMotion.current
    val last = remember { floatArrayOf(target ?: 0f) }
    val unwrapped = if (target == null) last[0] else last[0] + relativeBearing(target, last[0])
    SideEffect { last[0] = unwrapped }
    return animateFloatAsState(unwrapped, if (reducedMotion) tween(0) else tween(250), label = "arrow angle")
}

/**
 * One quiet line about UWB: another team member is finding precisely ([busy]), or the UWB arrow
 * waits for this phone to be held upright. Both are always laid out in one place, so the screen
 * does not shift when one appears.
 */
@Composable
private fun UwbNote(busy: Boolean, holdUpright: Boolean) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        QuietLine(R.string.find_uwb_busy, shown = busy)
        QuietLine(R.string.find_hold_upright, shown = holdUpright && !busy)
    }
}

@Composable
private fun QuietLine(text: Int, shown: Boolean) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().then(if (shown) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}),
    )
}

/** The distance in words from the signal, or in whole metres (at least 1) while UWB measures [metres]. */
@Composable
private fun DistanceWord(distance: Distance?, metres: Float?) {
    // Always laid out, so the screen does not shift when the first word appears.
    Box(Modifier.fillMaxWidth().heightIn(min = 32.dp), contentAlignment = Alignment.Center) {
        val text = when {
            metres != null -> stringResource(R.string.find_distance_metres, metres.roundToInt().coerceAtLeast(1))
            distance == Distance.NEAR -> stringResource(R.string.find_distance_near)
            distance == Distance.NEARBY -> stringResource(R.string.find_distance_nearby)
            distance == Distance.FAR -> stringResource(R.string.find_distance_far)
            else -> null
        }
        if (text != null) Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun WayWords(relativeDegrees: Float) {
    val shown = remember { arrayOfNulls<WayInWords>(1) }
    val word = wayInWords(relativeDegrees, shown[0])
    SideEffect { shown[0] = word }
    Text(
        stringResource(word.text),
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** The sweep step and its result in words; a UWB angle ([uwbDegrees]) needs neither sweep nor compass and is said instead. */
@Composable
private fun DirectionPanel(sweep: SweepState, sweepStale: Boolean, arrowDegrees: Float?, uwbDegrees: Float?, calibrate: Boolean, onFindDirection: () -> Unit) {
    val body = MaterialTheme.typography.bodyLarge
    val arrowShown = arrowDegrees != null && !sweepStale
    Column(Modifier.fillMaxWidth().widthIn(max = 320.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Reserved lines: the words change with the sweep, the layout does not.
        Column(Modifier.fillMaxWidth().heightIn(min = 88.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                uwbDegrees != null -> WayWords(uwbDegrees)
                sweep == SweepState.Idle -> Unit
                sweep is SweepState.Sweeping -> {
                    Text(stringResource(R.string.find_sweep_turn), style = body, textAlign = TextAlign.Center)
                    LinearProgressIndicator(progress = { sweep.progress }, modifier = Modifier.fillMaxWidth(0.6f))
                }
                sweep is SweepState.Done -> {
                    val direction = sweep.result as? SweepResult.Direction
                    // A fresh direction still holds; once the compass is calibrated its arrow comes back without a new sweep.
                    val waitsForCompass = direction != null && !sweepStale && calibrate
                    when {
                        arrowDegrees != null && !sweepStale -> WayWords(arrowDegrees)
                        direction?.clear == true && !waitsForCompass -> Text(stringResource(R.string.find_again_hint), style = body, textAlign = TextAlign.Center)
                    }
                    when {
                        direction == null -> Text(stringResource(R.string.find_sweep_unclear), style = body, textAlign = TextAlign.Center)
                        !direction.clear -> Text(stringResource(R.string.find_sweep_rough), style = body, textAlign = TextAlign.Center)
                    }
                }
            }
            if (uwbDegrees == null && asksToCalibrate(calibrate, sweep, arrowShown)) {
                Text(stringResource(R.string.find_calibrate), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        Button(onClick = onFindDirection, enabled = sweep !is SweepState.Sweeping, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (sweep is SweepState.Done) R.string.find_again else R.string.find_direction))
        }
    }
}

/** 0 when out of range or very weak, 1 when right next to it. */
internal fun closeness(signal: Int?): Float = if (signal == null) 0f else ((signal - WEAK_DBM).toFloat() / (STRONG_DBM - WEAK_DBM)).coerceIn(0.05f, 1f)

private const val ROUGH_ARROW_ALPHA = 0.35f
private const val WEAK_DBM = -100
private const val STRONG_DBM = -45

/** The ring with the arrow inside, [rough] drawn faded so it looks no surer than it is. */
@Composable
private fun ProximityRing(trend: Trend, signal: Int?, arrowDegrees: Float?, rough: Boolean, modifier: Modifier) {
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
    val arrowAngle = rememberArrowAngle(arrowDegrees)
    val arrowColor = if (rough) scheme.onSurface.copy(alpha = ROUGH_ARROW_ALPHA) else scheme.onSurface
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
        if (arrowDegrees != null) {
            Canvas(Modifier.fillMaxSize().testTag("find-arrow").semantics { arrowRough = rough }) {
                val radius = size.minDimension / 2
                val arrow = Path().apply {
                    moveTo(center.x, center.y - radius * 0.76f)
                    lineTo(center.x + radius * 0.11f, center.y - radius * 0.56f)
                    lineTo(center.x - radius * 0.11f, center.y - radius * 0.56f)
                    close()
                }
                rotate(arrowAngle.value, center) { drawPath(arrow, arrowColor) }
            }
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
