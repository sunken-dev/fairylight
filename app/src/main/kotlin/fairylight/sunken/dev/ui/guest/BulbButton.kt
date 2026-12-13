package fairylight.sunken.dev.ui.guest

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.theme.Glow
import fairylight.sunken.dev.ui.theme.Ink
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The guest's help button. Holding it for [holdMillis] calls [onTriggered] once; releasing
 * early or sliding off cancels. Accessibility services get the same function through a
 * click and a custom action, both behind a confirmation dialog, because holding is not
 * possible for everyone.
 */
@Composable
fun BulbButton(
    onTriggered: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    holdMillis: Long = 2_000,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val currentOnTriggered by rememberUpdatedState(onTriggered)
    var progress by remember { mutableFloatStateOf(0f) }
    var confirming by rememberSaveable { mutableStateOf(false) }

    val label = stringResource(R.string.bulb_label)
    val actionLabel = stringResource(R.string.bulb_action)

    fun trigger() {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
        )
        currentOnTriggered()
    }

    val glowAlpha = if (LocalReducedMotion.current) {
        0.55f
    } else {
        val pulse by rememberInfiniteTransition(label = "glow").animateFloat(
            initialValue = 0.35f,
            targetValue = 0.7f,
            animationSpec = infiniteRepeatable(tween(1_800, easing = LinearEasing), RepeatMode.Reverse),
            label = "glowAlpha",
        )
        pulse
    }

    Canvas(
        modifier
            .size(240.dp)
            .semantics {
                contentDescription = label
                role = Role.Button
                if (enabled) {
                    onClick(label = actionLabel) {
                        confirming = true
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(actionLabel) {
                            confirming = true
                            true
                        },
                    )
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled, holdMillis) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    var holdJob: Job? = null
                    holdJob = scope.launch {
                        val start = withFrameMillis { it }
                        while (true) {
                            val elapsed = withFrameMillis { it } - start
                            progress = (elapsed.toFloat() / holdMillis).coerceAtMost(1f)
                            if (elapsed >= holdMillis) break
                        }
                        trigger()
                    }
                    while (true) {
                        val change = awaitPointerEvent().changes.first()
                        if (!change.pressed || change.isOutOfBounds(size, extendedTouchPadding)) break
                    }
                    holdJob.cancel()
                    progress = 0f
                }
            },
    ) {
        drawBulb(glowAlpha = if (enabled) glowAlpha else 0.15f, progress = progress)
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.bulb_confirm_title)) },
            text = { Text(stringResource(R.string.bulb_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    trigger()
                }) { Text(stringResource(R.string.bulb_confirm_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    }
}

private fun DrawScope.drawBulb(glowAlpha: Float, progress: Float) {
    val c = center
    val r = size.minDimension / 2
    drawCircle(
        brush = Brush.radialGradient(listOf(Glow.copy(alpha = glowAlpha), Glow.copy(alpha = 0f)), center = c, radius = r),
        radius = r,
        center = c,
    )
    val bodySize = Size(r * 0.62f, r * 1.0f)
    val topLeft = Offset(c.x - bodySize.width / 2, c.y - bodySize.height / 2)
    drawOval(Glow, topLeft, bodySize)
    drawOval(Ink, topLeft, bodySize, style = Stroke(width = r * 0.06f))
    if (progress > 0f) {
        val ring = r * 0.86f
        drawArc(
            color = Glow,
            startAngle = -90f,
            sweepAngle = 360f * progress,
            useCenter = false,
            topLeft = Offset(c.x - ring, c.y - ring),
            size = Size(ring * 2, ring * 2),
            style = Stroke(width = r * 0.07f, cap = StrokeCap.Round),
        )
    }
}
