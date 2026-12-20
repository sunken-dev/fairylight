package fairylight.sunken.dev.ui.guest

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import kotlin.math.min
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import fairylight.sunken.dev.haptics.SentHaptics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.theme.Cream
import fairylight.sunken.dev.ui.theme.FireflyLight
import fairylight.sunken.dev.ui.theme.Ink
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The guest's help button. Holding it for [holdMillis] calls [onTriggered] once; releasing
 * early, sliding off or drifting more than 48 dp, a parent scrolling before the finger came to
 * rest, or the bulb becoming disabled cancels.
 * Accessibility services and keyboards (Enter, Space, D-pad centre) get the same function
 * behind a confirmation dialog, because holding is not possible for everyone.
 */
@Composable
fun BulbButton(
    onTriggered: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    holdMillis: Long = 2_000,
    /** Shown under the firefly and part of the touch area, so holding the text works too. */
    caption: (@Composable () -> Unit)? = null,
    /** Told when the firefly comes into use (true: touched, or its confirmation is open) and when that ends (false). */
    onHoldingChange: (Boolean) -> Unit = {},
    /** Vibrate as the call leaves; false where the caller vibrates only once the call is really out. */
    vibrateOnCall: Boolean = true,
) {
    val context = LocalContext.current
    val sentHaptics = remember(context) { SentHaptics(context.applicationContext) }
    val currentOnTriggered by rememberUpdatedState(onTriggered)
    var progress by remember { mutableFloatStateOf(0f) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    val label = stringResource(R.string.bulb_action)

    // Pressed from the first touch, not only once the hold timer has ticked, so a hold that starts
    // at the last moment of a time window still counts.
    var pressed by remember { mutableStateOf(false) }
    val currentOnHoldingChange by rememberUpdatedState(onHoldingChange)
    val reported = remember { BooleanArray(1) }
    // Synchronous on touch, so a listener's time window sees the touch at once.
    fun reportInUse() {
        val inUse = pressed || confirming
        if (inUse != reported[0]) {
            reported[0] = inUse
            currentOnHoldingChange(inUse)
        }
    }
    LaunchedEffect(confirming) { reportInUse() }

    LaunchedEffect(enabled) {
        if (!enabled) {
            confirming = false
            progress = 0f
        }
    }

    val reducedMotion = LocalReducedMotion.current
    val layers = rememberFireflyLayers()
    // Each touch that ends lets the resting glow breathe again for a while.
    var wake by remember { mutableIntStateOf(0) }
    // Read only while drawing: the resting glow repaints the firefly but never recomposes the button.
    val pulse = rememberRestingGlow(enabled, reducedMotion, wake)
    // Wing beat: runs only while held (and while settling after release), so an idle screen costs no frames.
    // The beat quickens and widens the longer the firefly is held; on release it settles smoothly.
    var flap by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        while (true) {
            snapshotFlow { progress > 0f }.first { it }
            var phase = 0f
            var amplitude = 0f
            var last = withFrameNanos { it }
            while (progress > 0f || amplitude > 0.3f) {
                withFrameNanos { now ->
                    val seconds = (now - last) / 1_000_000_000f
                    last = now
                    amplitude += (wingFlapDegrees(progress) - amplitude) * min(1f, seconds * 14f)
                    phase = (phase + seconds * (3.5f + 4f * progress)) % 1f
                    flap = amplitude * wingStroke(phase)
                }
            }
            flap = 0f
        }
    }
    // After firing the light fades back from full brightness instead of dropping at once.
    val flash = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    fun trigger() {
        if (!reducedMotion) {
            scope.launch {
                flash.snapTo(1f)
                flash.animateTo(0f, tween(900))
            }
        }
        if (vibrateOnCall) sentHaptics.sent()
        currentOnTriggered()
    }


    // The touch area is larger than the drawing: the whole band around the firefly and its text counts.
    Box(
        modifier
            .fillMaxWidth()
            .widthIn(max = TOUCH_WIDTH)
            .semantics {
                contentDescription = label
                role = Role.Button
                if (enabled) {
                    onClick(label = label) {
                        confirming = true
                        true
                    }
                } else {
                    disabled()
                }
            }
            .onKeyEvent { event ->
                val activates = event.key == Key.Enter || event.key == Key.Spacebar ||
                    event.key == Key.DirectionCenter || event.key == Key.NumPadEnter
                if (enabled && activates && event.type == KeyEventType.KeyUp) {
                    confirming = true
                    true
                } else {
                    false
                }
            }
            .focusable(enabled, interactionSource)
            .pointerInput(enabled, holdMillis) {
                if (!enabled) return@pointerInput
                // The hold timer is a child of the gesture, so restarting or cancelling the
                // gesture (e.g. the bulb becoming disabled) also stops the timer.
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val maxDrift = MAX_DRIFT.toPx()
                        var grabbed = false
                        pressed = true
                        reportInUse()
                        val holdJob = launch {
                            val start = withFrameMillis { it }
                            while (true) {
                                val elapsed = withFrameMillis { it } - start
                                progress = (elapsed.toFloat() / holdMillis).coerceAtMost(1f)
                                if (elapsed >= holdMillis) break
                            }
                            trigger()
                        }
                        try {
                            while (true) {
                                // A finger that stays a moment is a hold: from then on the firefly keeps the
                                // touch, so a scrolling parent never takes it and a small drift is fine.
                                val main = awaitPointerEvent(PointerEventPass.Main).changes.first()
                                if (main.pressed && main.uptimeMillis - down.uptimeMillis >= GRAB_AFTER_MILLIS) grabbed = true
                                if (grabbed) main.consume()
                                // Final pass: before the grab, a scrolling parent has had its chance to take the move.
                                val change = awaitPointerEvent(PointerEventPass.Final).changes.first()
                                val drift = (change.position - down.position).getDistance()
                                val cancelled = !change.pressed || (!grabbed && change.isConsumed) || drift > maxDrift || !change.position.isInside(size)
                                if (cancelled) break
                            }
                        } finally {
                            holdJob.cancel()
                            progress = 0f
                            pressed = false
                            wake++
                            reportInUse()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        FireflyAndCaption(
            firefly = {
                Canvas(Modifier) {
                    val look = bulbLook(progress = maxOf(progress, flash.value), pulse = pulse.value)
                    drawBulb(layers, look, enabled = enabled, progress = progress, flap = flap, focused = focused)
                }
            },
            caption = { caption?.invoke() },
        )
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.bulb_confirm_title)) },
            text = { Text(stringResource(R.string.bulb_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    if (enabled) trigger()
                }) { Text(stringResource(R.string.bulb_confirm_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    }
}

/**
 * The firefly drawn as a square of at most [MAX_FIREFLY] with the caption below it, together no
 * taller than the height offered: the caption keeps its size, the firefly takes what is left, but
 * not less than [MIN_FIREFLY]; their smallest height together is the min intrinsic height. Where
 * there is room the two are centred in a touch area of at least [TOUCH_HEIGHT].
 */
@Composable
private fun FireflyAndCaption(firefly: @Composable () -> Unit, caption: @Composable () -> Unit) {
    Layout(contents = listOf(firefly, caption), measurePolicy = FireflyAndCaptionPolicy)
}

private object FireflyAndCaptionPolicy : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
        val (fireflies, captions) = measurables
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val captionPlaced = captions.map { it.measure(loose) }
        val captionHeight = captionPlaced.sumOf { it.height }
        val side = minOf(MAX_FIREFLY.roundToPx(), constraints.maxWidth, constraints.maxHeight - captionHeight)
            .coerceAtLeast(minOf(MIN_FIREFLY.roundToPx(), constraints.maxWidth))
        val fireflyPlaced = fireflies.map { it.measure(Constraints.fixed(side, side)) }
        val width = constraints.constrainWidth(maxOf(side, captionPlaced.maxOfOrNull { it.width } ?: 0))
        val height = constraints.constrainHeight(maxOf(side + captionHeight, TOUCH_HEIGHT.roundToPx()))
        return layout(width, height) {
            var y = ((height - side - captionHeight) / 2).coerceAtLeast(0)
            fireflyPlaced.forEach { it.placeRelative((width - side) / 2, y) }
            y += side
            for (placeable in captionPlaced) {
                placeable.placeRelative((width - placeable.width) / 2, y)
                y += placeable.height
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int): Int =
        minOf(MIN_FIREFLY.roundToPx(), width) + measurables[1].sumOf { it.minIntrinsicHeight(width) }
}

/** The firefly's size wherever there is room for it. */
private val MAX_FIREFLY = 280.dp

/** The smallest the firefly gets where there is little room. */
internal val MIN_FIREFLY = 56.dp

/** How the firefly looks while resting ([pulse] 0..1) or held ([progress] 0..1 until it fires). */
@Immutable
data class BulbLook(val color: Color, val glowAlpha: Float, val glowRadius: Float, val rays: Float)

/** The resting glow with reduced motion or while the firefly cannot be used. */
/** The resting glow's level while it holds still. */
private const val STILL_PULSE = 0.5f

/** Slow breaths of the resting glow after the firefly appears or is touched, then it holds still. */
private const val BREATHS = 2

/** Half a breath: from dim to bright or back. */
private const val BREATH_MILLIS = 1_800

/**
 * The firefly's resting glow (0..1): it breathes [BREATHS] slow breaths when the firefly appears
 * and again after each touch ([wake] changes), then holds still, so a screen left open (the guest
 * home, the lock-screen call) costs no frames. Still from the start with reduced motion or while
 * the firefly is disabled.
 */
@Composable
internal fun rememberRestingGlow(enabled: Boolean, reducedMotion: Boolean, wake: Int): State<Float> {
    val glow = remember { Animatable(STILL_PULSE) }
    LaunchedEffect(enabled, reducedMotion, wake) {
        if (!enabled || reducedMotion) {
            glow.snapTo(STILL_PULSE)
            return@LaunchedEffect
        }
        // From the still level up to bright, the breaths, and back down to the still level.
        glow.animateTo(1f, tween((BREATH_MILLIS * (1f - glow.value)).toInt(), easing = LinearEasing))
        repeat(BREATHS) { breath ->
            glow.animateTo(0f, tween(BREATH_MILLIS, easing = LinearEasing))
            if (breath < BREATHS - 1) glow.animateTo(1f, tween(BREATH_MILLIS, easing = LinearEasing))
        }
        glow.animateTo(STILL_PULSE, tween((BREATH_MILLIS * STILL_PULSE).toInt(), easing = LinearEasing))
    }
    return glow.asState()
}

/** The body before it is held: greyed out, so lighting it up is the feedback. */
val UnlitBody = Color(0xFF77738A)

fun bulbLook(progress: Float, pulse: Float): BulbLook {
    val p = progress.coerceIn(0f, 1f)
    // Ease-out: most of the light comes in the first part of the hold, so it answers the touch at once.
    val eased = 0.75f * (1 - (1 - p) * (1 - p) * (1 - p)) + 0.25f * p
    val resting = 0.08f + 0.14f * pulse.coerceIn(0f, 1f)
    return BulbLook(
        color = if (p == 0f) UnlitBody else lerp(UnlitBody, FireflyLight, eased),
        glowAlpha = resting * (1 - eased) + eased,
        glowRadius = 0.7f + 0.9f * eased,
        rays = eased,
    )
}

/**
 * One wing beat over [phase] 0..1 as a position from 1 (up) to -1 (down): a quick, eased
 * downstroke in the first 35 % of the beat, then a slower recovery upstroke.
 */
fun wingStroke(phase: Float): Float {
    val p = phase - kotlin.math.floor(phase)
    return if (p < DOWNSTROKE) {
        kotlin.math.cos(Math.PI * p / DOWNSTROKE).toFloat()
    } else {
        -kotlin.math.cos(Math.PI * (p - DOWNSTROKE) / (1 - DOWNSTROKE)).toFloat()
    }
}

private const val DOWNSTROKE = 0.35f

/** How far each wing swings up and down while held; still when resting. */
fun wingFlapDegrees(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    // The wings beat clearly from the first touch and widen from there.
    return if (p == 0f) 0f else 8f + 8f * p
}

/** How long a finger has to rest before the firefly keeps the touch from a scrolling parent. */
private const val GRAB_AFTER_MILLIS = 200L

/** How far a held finger may drift (a tremor, a nudge in the crowd) before the hold is cancelled. */
private val MAX_DRIFT = 48.dp

private val TOUCH_WIDTH = 420.dp
private val TOUCH_HEIGHT = 300.dp

/** Sliding a finger out of the touch area cancels the hold. */
private fun Offset.isInside(size: IntSize): Boolean = x in 0f..size.width.toFloat() && y in 0f..size.height.toFloat()

/** The user's logo cut into layers (branding/export-icons.sh); positions are in layer pixels. */
class FireflyLayers(
    val base: ImageBitmap,
    val leftWing: ImageBitmap,
    val rightWing: ImageBitmap,
    val body: ImageBitmap,
    val rays: ImageBitmap,
) {
    companion object {
        /** Where the wings meet the body, and the middle of the body, in the 705 x 585 layers. */
        val leftRoot = Offset(302f, 180f)
        val rightRoot = Offset(403f, 180f)
        val bodyCenter = Offset(352.5f, 316.5f)
    }
}

@Composable
private fun rememberFireflyLayers(): FireflyLayers {
    val base = ImageBitmap.imageResource(R.drawable.firefly_base)
    val leftWing = ImageBitmap.imageResource(R.drawable.firefly_wl)
    val rightWing = ImageBitmap.imageResource(R.drawable.firefly_wr)
    val body = ImageBitmap.imageResource(R.drawable.firefly_body)
    val rays = ImageBitmap.imageResource(R.drawable.firefly_rays)
    return remember(base, leftWing, rightWing, body, rays) { FireflyLayers(base, leftWing, rightWing, body, rays) }
}

private fun DrawScope.drawBulb(layers: FireflyLayers, look: BulbLook, enabled: Boolean, progress: Float, flap: Float, focused: Boolean) {
    val c = center
    val r = size.minDimension / 2
    val art = layers.base
    val scale = size.minDimension * 0.94f / art.width
    withTransform({
        translate(c.x - art.width * scale / 2, c.y - art.height * scale / 2)
        scale(scale, scale, pivot = Offset.Zero)
    }) {
        drawFirefly(layers, look, flap, alpha = if (enabled) 1f else 0.4f)
    }
    if (focused) {
        drawCircle(Cream, radius = r * 0.97f, center = c, style = Stroke(width = r * 0.03f))
    }
    if (progress > 0f) {
        val ring = r * 0.97f
        drawArc(
            color = look.color,
            startAngle = -90f,
            sweepAngle = 360f * progress,
            useCenter = false,
            topLeft = Offset(c.x - ring, c.y - ring),
            size = Size(ring * 2, ring * 2),
            style = Stroke(width = r * 0.03f, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawFirefly(layers: FireflyLayers, look: BulbLook, flap: Float, alpha: Float) {
    // Glow behind the body; it may reach beyond the button's bounds while held (not clipped).
    val glowRadius = 230f * look.glowRadius
    drawCircle(
        brush = Brush.radialGradient(
            0f to look.color.copy(alpha = look.glowAlpha * alpha),
            0.4f to look.color.copy(alpha = look.glowAlpha * alpha * 0.4f),
            1f to look.color.copy(alpha = 0f),
            center = FireflyLayers.bodyCenter,
            radius = glowRadius,
        ),
        radius = glowRadius,
        center = FireflyLayers.bodyCenter,
    )
    // Positive degrees turn clockwise: the left wing's tip goes up, the right one mirrors it.
    rotate(flap, FireflyLayers.leftRoot) { drawImage(layers.leftWing, alpha = alpha) }
    rotate(-flap, FireflyLayers.rightRoot) { drawImage(layers.rightWing, alpha = alpha) }
    drawImage(layers.base, alpha = alpha)
    drawImage(layers.rays, alpha = alpha * (0.35f + 0.65f * look.rays))
    // The body layer is white; multiplying tints it from grey to the light's colour.
    drawImage(layers.body, alpha = alpha, colorFilter = ColorFilter.tint(look.color, BlendMode.Modulate))
}
