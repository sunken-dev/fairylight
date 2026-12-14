package fairylight.sunken.dev.ui.guest

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import kotlin.math.min
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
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
 * early, sliding off, a parent scrolling, or the bulb becoming disabled cancels.
 * Accessibility services and keyboards (Enter, Space, D-pad centre) get the same function
 * behind a confirmation dialog, because holding is not possible for everyone.
 */
@Composable
fun BulbButton(
    onTriggered: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    holdMillis: Long = 2_000,
) {
    val view = LocalView.current
    val currentOnTriggered by rememberUpdatedState(onTriggered)
    var progress by remember { mutableFloatStateOf(0f) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    val label = stringResource(R.string.bulb_action)

    LaunchedEffect(enabled) {
        if (!enabled) {
            confirming = false
            progress = 0f
        }
    }

    val reducedMotion = LocalReducedMotion.current
    val pulse = if (reducedMotion) {
        0.5f
    } else {
        val value by rememberInfiniteTransition(label = "glow").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1_800, easing = LinearEasing), RepeatMode.Reverse),
            label = "pulse",
        )
        value
    }
    // Wing beat: the phase always runs, but the amplitude is zero unless the firefly is held.
    val flapPhase = if (reducedMotion) {
        0f
    } else {
        val phase by rememberInfiniteTransition(label = "flap").animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(280, easing = LinearEasing)),
            label = "flapPhase",
        )
        phase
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
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
        )
        currentOnTriggered()
    }


    Canvas(
        modifier
            .size(280.dp)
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
                        if (!down.position.isOnBulb(size)) return@awaitEachGesture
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
                                // Final pass: a scrolling parent has had its chance to consume the move.
                                val change = awaitPointerEvent(PointerEventPass.Final).changes.first()
                                val cancelled = !change.pressed || change.isConsumed || !change.position.isOnBulb(size)
                                if (cancelled) break
                            }
                        } finally {
                            holdJob.cancel()
                            progress = 0f
                        }
                    }
                }
            },
    ) {
        val look = bulbLook(progress = maxOf(progress, flash.value), pulse = pulse)
        val flap = if (reducedMotion) 0f else wingFlapDegrees(progress) * kotlin.math.sin(flapPhase)
        drawBulb(look, enabled = enabled, progress = progress, flap = flap, focused = focused)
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

/** How the firefly looks while resting ([pulse] 0..1) or held ([progress] 0..1 until it fires). */
@Immutable
data class BulbLook(val color: Color, val glowAlpha: Float, val glowRadius: Float, val rays: Float)

/** The body before it is held: greyed out, so lighting it up is the feedback. */
val UnlitBody = Color(0xFF77738A)

fun bulbLook(progress: Float, pulse: Float): BulbLook {
    val p = progress.coerceIn(0f, 1f)
    val eased = p * p * (3 - 2 * p)
    val resting = 0.08f + 0.14f * pulse.coerceIn(0f, 1f)
    return BulbLook(
        color = if (p == 0f) UnlitBody else lerp(UnlitBody, FireflyLight, eased),
        glowAlpha = resting * (1 - eased) + eased,
        glowRadius = 0.7f + 0.9f * eased,
        rays = eased,
    )
}

/** How far each wing swings up and down while held; still when resting. */
fun wingFlapDegrees(progress: Float): Float = 22f * progress.coerceIn(0f, 1f)

/** Only the round area counts, not the transparent corners of its square. */
private fun Offset.isOnBulb(size: IntSize): Boolean {
    val radius = min(size.width, size.height) / 2f
    return (this - Offset(size.width / 2f, size.height / 2f)).getDistance() <= radius
}

/** The logo's firefly in its own 1254-unit coordinate space (branding geometry). */
private object FireflyArt {
    const val CX = 627f
    const val CY = 615f
    const val WIDTH = 1_000f
    const val STROKE = 28f
    const val HALO = 7f
    val Rainbow = listOf(0xFFEE7B76, 0xFFF5A86E, 0xFFF9D86B, 0xFF8CCB8F, 0xFF7FA9E0, 0xFFA98AD9).map { Color(it) }
    val bodyCenter = Offset(CX, 672f)
    val leftRoot = Offset(586f, 452f)
    val rightRoot = Offset(2 * CX - 586f, 452f)

    private const val LEFT_WING_OUTLINE = "M586,452 L206,420 C170,417 158,442 174,466 C250,576 440,636 604,532"
    private const val LEFT_WING = "$LEFT_WING_OUTLINE C590,510 578,480 586,452 Z"
    val leftWingOutline = path(LEFT_WING_OUTLINE)
    val rightWingOutline = path(mirror(LEFT_WING_OUTLINE))
    val leftWing = path(LEFT_WING)
    val rightWing = path(mirror(LEFT_WING))
    val antennae = listOf(path("M590,330 L540,272"), path(mirror("M590,330 L540,272")))
    val head = path("M561,382 A66,66 0 1,0 693,382 A66,66 0 1,0 561,382 Z")
    val thorax = path("M627,544 C566,508 552,470 584,452 C602,442 618,448 627,460 C636,448 652,442 670,452 C702,470 688,508 627,544 Z")
    val body = path("M567,672 A60,124 0 1,0 687,672 A60,124 0 1,0 567,672 Z")
    val rays: List<Pair<Offset, Offset>> = listOf(12, 26, 42, 59, 75, 90, 105, 121, 138, 154, 168).map { deg ->
        val a = Math.toRadians(deg.toDouble())
        fun at(r: Float) = Offset(CX + r * kotlin.math.cos(a).toFloat(), 650f + r * kotlin.math.sin(a).toFloat())
        at(232f) to at(312f)
    }

    private fun path(d: String): Path = PathParser().parsePathString(d).toPath()

    private fun mirror(d: String): String = Regex("""(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""").replace(d) {
        "${2 * CX - it.groupValues[1].toFloat()},${it.groupValues[2]}"
    }
}

private fun DrawScope.drawBulb(look: BulbLook, enabled: Boolean, progress: Float, flap: Float, focused: Boolean) {
    val c = center
    val r = size.minDimension / 2
    val scale = size.minDimension / FireflyArt.WIDTH
    val alpha = if (enabled) 1f else 0.4f
    withTransform({
        translate(c.x - FireflyArt.CX * scale, c.y - FireflyArt.CY * scale)
        scale(scale, scale, pivot = Offset.Zero)
    }) {
        drawFirefly(look, flap, alpha)
    }
    if (focused) {
        drawCircle(Cream, radius = r * 0.97f, center = c, style = Stroke(width = r * 0.03f))
    }
    if (progress > 0f) {
        val ring = r * 0.93f
        drawArc(
            color = look.color,
            startAngle = -90f,
            sweepAngle = 360f * progress,
            useCenter = false,
            topLeft = Offset(c.x - ring, c.y - ring),
            size = Size(ring * 2, ring * 2),
            style = Stroke(width = r * 0.035f, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawFirefly(look: BulbLook, flap: Float, alpha: Float) {
    val art = FireflyArt
    // Glow behind the body; it may reach beyond the button's bounds while held (not clipped).
    val glowRadius = 300f * look.glowRadius
    drawCircle(
        brush = Brush.radialGradient(
            0f to look.color.copy(alpha = look.glowAlpha * alpha),
            0.4f to look.color.copy(alpha = look.glowAlpha * alpha * 0.4f),
            1f to look.color.copy(alpha = 0f),
            center = art.bodyCenter,
            radius = glowRadius,
        ),
        radius = glowRadius,
        center = art.bodyCenter,
    )
    if (look.rays > 0f) {
        art.rays.forEach { (from, to) ->
            drawLine(look.color, from, to, strokeWidth = art.STROKE, cap = StrokeCap.Round, alpha = look.rays * alpha)
        }
    }
    val halo = Stroke(width = art.STROKE + 2 * art.HALO, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val ink = Stroke(width = art.STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun wing(outline: Path, shape: Path, root: Offset, degrees: Float) = rotate(degrees, root) {
        clipPath(shape) {
            val top = 428f
            art.Rainbow.forEachIndexed { i, color ->
                val bottom = top + (i + 1) * 25f + if (i == art.Rainbow.lastIndex) 80f else 0f
                drawRect(color, Offset(150f, top + i * 25f), Size(954f, bottom - (top + i * 25f)), alpha = alpha)
            }
        }
        drawPath(outline, Cream, style = halo, alpha = alpha)
        drawPath(outline, Ink, style = ink, alpha = alpha)
    }
    // Positive degrees turn clockwise: the left wing's tip goes up, the right one mirrors it.
    wing(art.leftWingOutline, art.leftWing, art.leftRoot, flap)
    wing(art.rightWingOutline, art.rightWing, art.rightRoot, -flap)
    val parts = art.antennae + listOf(art.head, art.thorax)
    parts.forEach { drawPath(it, Cream, style = halo, alpha = alpha) }
    drawPath(art.body, Cream, style = halo, alpha = alpha)
    drawPath(art.body, look.color, alpha = alpha)
    parts.forEach { drawPath(it, Ink, style = ink, alpha = alpha) }
    drawPath(art.body, Ink, style = ink, alpha = alpha)
}
