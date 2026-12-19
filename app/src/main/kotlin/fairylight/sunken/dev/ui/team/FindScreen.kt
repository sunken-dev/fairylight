package fairylight.sunken.dev.ui.team

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.key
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
 * upright in portrait for that angle. Held sideways (a window wider than tall) the ring stands on
 * the start side and everything else beside it. Every line keeps a place as high as its longest
 * text, so nothing moves while the values change, held either way and at any font size.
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
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val room = maxHeight
            val ringPaneWidth = maxWidth * 0.4f
            val ring = @Composable { modifier: Modifier -> ProximityRing(trend, signal, arrow, rough, modifier.testTag("find-ring")) }
            val distanceWord = @Composable { DistanceWord(distance, ranging?.metres) }
            val note = @Composable { UwbNote(busy = uwb == UwbState.Busy, holdUpright = holdUpright) }
            if (maxWidth > maxHeight) {
                // Held sideways: the ring as high as the window allows on the start side, everything
                // else beside it, scrolling only when it does not fit.
                Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(
                        Modifier.fillMaxHeight().widthIn(max = ringPaneWidth).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    ) {
                        ring(Modifier.weight(1f, fill = false).aspectRatio(1f, matchHeightConstraintsFirst = true))
                        ZoneChip(zone)
                        distanceWord()
                    }
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = room).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    ) {
                        HintLines(trend, zone, guessing)
                        note()
                        DirectionPanel(sweep, sweepStale, arrowDegrees, uwbDegrees, calibrate, onFindDirection, Modifier.fillMaxWidth())
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    ring(Modifier.widthIn(max = 260.dp).fillMaxWidth())
                    ZoneChip(zone)
                    HintLines(trend, zone, guessing)
                    note()
                    distanceWord()
                    DirectionPanel(sweep, sweepStale, arrowDegrees, uwbDegrees, calibrate, onFindDirection, Modifier.fillMaxWidth().widthIn(max = 320.dp))
                }
            }
        }
    }
}

/** Laid out also while hidden, so its place stays and nothing moves when it shows; hidden, it is neither seen nor read. */
private fun Modifier.shownIf(shown: Boolean): Modifier = if (shown) this else this.alpha(0f).clearAndSetSemantics {}

/** The hint for the trend and the guessing line, each in a place as high as its longest text. */
@Composable
private fun HintLines(trend: Trend, zone: String?, guessing: Boolean) {
    val body = MaterialTheme.typography.bodyLarge
    val lost = if (zone != null) stringResource(R.string.find_lost_zone, zone) else stringResource(R.string.find_lost)
    Column(Modifier.fillMaxWidth().testTag("find-hint"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.find_hint), style = body, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().shownIf(trend != Trend.LOST))
            Text(lost, style = body, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().shownIf(trend == Trend.LOST))
        }
        Text(
            stringResource(R.string.find_guessing),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().shownIf(guessing),
        )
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
 * [ON_TARGET_DEGREES] until it is more than [HYSTERESIS_DEGREES] past that or gone, so an arrow
 * that comes back is felt again.
 */
internal fun pointsTheWay(relativeDegrees: Float?, pointed: Boolean): Boolean = when {
    relativeDegrees == null -> false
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
        modifier = Modifier.fillMaxWidth().shownIf(shown),
    )
}

/** The distance in words from the signal, or in whole metres (at least 1) while UWB measures [metres]; its place fits every word. */
@Composable
private fun DistanceWord(distance: Distance?, metres: Float?) {
    val words = listOf(
        stringResource(R.string.find_distance_near),
        stringResource(R.string.find_distance_nearby),
        stringResource(R.string.find_distance_far),
        stringResource(R.string.find_distance_metres, (metres ?: 1f).roundToInt().coerceAtLeast(1)),
    )
    val shown = when {
        metres != null -> METRES
        distance == Distance.NEAR -> 0
        distance == Distance.NEARBY -> 1
        distance == Distance.FAR -> 2
        else -> null
    }
    Box(contentAlignment = Alignment.Center) {
        words.forEachIndexed { index, word ->
            Text(word, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.shownIf(index == shown))
        }
    }
}

private const val METRES = 3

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

/**
 * The sweep step and its result in words; a UWB angle ([uwbDegrees]) needs neither sweep nor
 * compass and is said instead. Its lines keep fixed places: the way or the turn's progress, the
 * sweep in words, the calibration prompt and the button, each as high as its longest content.
 */
@Composable
private fun DirectionPanel(
    sweep: SweepState,
    sweepStale: Boolean,
    arrowDegrees: Float?,
    uwbDegrees: Float?,
    calibrate: Boolean,
    onFindDirection: () -> Unit,
    modifier: Modifier,
) {
    val body = MaterialTheme.typography.bodyLarge
    val arrowShown = arrowDegrees != null && !sweepStale
    val sweepWords = listOf(R.string.find_sweep_turn, R.string.find_sweep_rough, R.string.find_sweep_unclear, R.string.find_again_hint)
    val saying = if (uwbDegrees != null) null else sweepSaying(sweep, sweepStale, arrowShown, calibrate)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                WayInWords.entries.forEach { Text(stringResource(it.text), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.shownIf(false)) }
                val way = uwbDegrees ?: arrowDegrees.takeIf { sweep is SweepState.Done && arrowShown }
                // The UWB angle and the sweep's arrow each keep their own word, so a switch is said at once.
                if (way != null) key(uwbDegrees != null) { WayWords(way) }
                LinearProgressIndicator(
                    progress = { (sweep as? SweepState.Sweeping)?.progress ?: 0f },
                    modifier = Modifier.fillMaxWidth(0.6f).shownIf(uwbDegrees == null && sweep is SweepState.Sweeping),
                )
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                sweepWords.forEach { words ->
                    Text(stringResource(words), style = body, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().shownIf(words == saying))
                }
            }
            Text(
                stringResource(R.string.find_calibrate),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().shownIf(uwbDegrees == null && asksToCalibrate(calibrate, sweep, arrowShown)),
            )
        }
        Button(onClick = onFindDirection, enabled = sweep !is SweepState.Sweeping, modifier = Modifier.fillMaxWidth().testTag("find-button")) {
            Box(contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.find_direction), textAlign = TextAlign.Center, modifier = Modifier.shownIf(sweep !is SweepState.Done))
                Text(stringResource(R.string.find_again), textAlign = TextAlign.Center, modifier = Modifier.shownIf(sweep is SweepState.Done))
            }
        }
    }
}

/** What the sweep says in words, if anything: turning, a rough or no direction, or to find again. */
private fun sweepSaying(sweep: SweepState, sweepStale: Boolean, arrowShown: Boolean, calibrate: Boolean): Int? = when (sweep) {
    SweepState.Idle -> null
    is SweepState.Sweeping -> R.string.find_sweep_turn
    is SweepState.Done -> {
        val direction = sweep.result as? SweepResult.Direction
        // A fresh direction still holds; once the compass is calibrated its arrow comes back without a new sweep.
        val waitsForCompass = direction != null && !sweepStale && calibrate
        when {
            direction == null -> R.string.find_sweep_unclear
            !direction.clear -> R.string.find_sweep_rough
            !arrowShown && !waitsForCompass -> R.string.find_again_hint
            else -> null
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
