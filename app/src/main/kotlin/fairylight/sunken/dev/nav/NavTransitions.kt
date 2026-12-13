package fairylight.sunken.dev.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith

private const val SLIDE_MILLIS = 320
private const val FADE_MILLIS = 150

/**
 * Opening a screen slides it in from the end edge while the old one drifts back and dims;
 * going back (button, gesture or predictive back) is the exact reverse, with the leaving
 * screen on top. With animations switched off in the system settings screens only cross-fade.
 */
internal fun <S> AnimatedContentTransitionScope<S>.forward(reducedMotion: Boolean): ContentTransform {
    if (reducedMotion) return fadeIn(tween(FADE_MILLIS)) togetherWith fadeOut(tween(FADE_MILLIS))
    val spec = tween<androidx.compose.ui.unit.IntOffset>(SLIDE_MILLIS, easing = FastOutSlowInEasing)
    return slideIntoContainer(SlideDirection.Start, spec) togetherWith
        (slideOutOfContainer(SlideDirection.Start, spec) { it / 4 } + fadeOut(tween(SLIDE_MILLIS), targetAlpha = 0.3f))
}

internal fun <S> AnimatedContentTransitionScope<S>.backward(reducedMotion: Boolean): ContentTransform {
    if (reducedMotion) return fadeIn(tween(FADE_MILLIS)) togetherWith fadeOut(tween(FADE_MILLIS))
    val spec = tween<androidx.compose.ui.unit.IntOffset>(SLIDE_MILLIS, easing = FastOutSlowInEasing)
    return ContentTransform(
        targetContentEnter = slideIntoContainer(SlideDirection.End, spec) { it / 4 } + fadeIn(tween(SLIDE_MILLIS), initialAlpha = 0.3f),
        initialContentExit = slideOutOfContainer(SlideDirection.End, spec),
        targetContentZIndex = -1f,
    )
}
