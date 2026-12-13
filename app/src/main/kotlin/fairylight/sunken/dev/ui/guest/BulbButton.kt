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
import androidx.compose.ui.graphics.StrokeCap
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
import fairylight.sunken.dev.ui.theme.Glow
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
            .size(240.dp)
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
        drawBulb(look, enabled = enabled, progress = progress, focused = focused)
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

/** How the light looks while resting ([pulse] 0..1) or held ([progress] 0..1 until it fires). */
@Immutable
data class BulbLook(val color: Color, val glowAlpha: Float, val glowRadius: Float)

private val WhiteHot = Color(0xFFFFFCF0)

fun bulbLook(progress: Float, pulse: Float): BulbLook {
    val p = progress.coerceIn(0f, 1f)
    val eased = p * p * (3 - 2 * p)
    val resting = 0.35f + 0.35f * pulse.coerceIn(0f, 1f)
    return BulbLook(
        color = if (p == 0f) Glow else lerp(Glow, WhiteHot, eased),
        glowAlpha = resting * (1 - eased) + eased,
        glowRadius = 1f + 0.6f * eased,
    )
}

/** Only the round light counts, not the transparent corners of its square. */
private fun Offset.isOnBulb(size: IntSize): Boolean {
    val radius = min(size.width, size.height) / 2f
    return (this - Offset(size.width / 2f, size.height / 2f)).getDistance() <= radius
}

private fun DrawScope.drawBulb(look: BulbLook, enabled: Boolean, progress: Float, focused: Boolean) {
    val c = center
    val r = size.minDimension / 2
    // The glow may reach beyond the button's bounds while held; it is not clipped.
    val glowRadius = r * look.glowRadius
    val glowAlpha = if (enabled) look.glowAlpha else 0.15f
    drawCircle(
        brush = Brush.radialGradient(
            0f to look.color.copy(alpha = glowAlpha),
            0.45f to look.color.copy(alpha = glowAlpha * 0.45f),
            1f to look.color.copy(alpha = 0f),
            center = c,
            radius = glowRadius,
        ),
        radius = glowRadius,
        center = c,
    )
    val bodySize = Size(r * 0.62f, r * 1.0f)
    val topLeft = Offset(c.x - bodySize.width / 2, c.y - bodySize.height / 2)
    drawOval(look.color, topLeft, bodySize, alpha = if (enabled) 1f else 0.4f)
    drawOval(Ink, topLeft, bodySize, style = Stroke(width = r * 0.06f))
    if (focused) {
        drawCircle(Cream, radius = r * 0.97f, center = c, style = Stroke(width = r * 0.03f))
    }
    if (progress > 0f) {
        val ring = r * 0.86f
        drawArc(
            color = look.color,
            startAngle = -90f,
            sweepAngle = 360f * progress,
            useCenter = false,
            topLeft = Offset(c.x - ring, c.y - ring),
            size = Size(ring * 2, ring * 2),
            style = Stroke(width = r * 0.07f, cap = StrokeCap.Round),
        )
    }
}
