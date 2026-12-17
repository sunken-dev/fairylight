package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import fairylight.sunken.dev.ui.theme.Night

/** The night sky behind every screen: a faint warm glow from the top fading into the night colour. */
@Composable
fun NightBackdrop(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Night)
            .drawWithCache {
                val (center, radius) = glowFor(size)
                val glow = Brush.radialGradient(colors = listOf(GLOW, Night), center = center, radius = radius)
                onDrawBehind { drawRect(glow) }
            },
    ) { content() }
}

/** Centre and radius of the glow: top centre, reaching a little past the middle of the longer side, on every screen size. */
internal fun glowFor(size: Size): Pair<Offset, Float> = Offset(size.width / 2, 0f) to size.maxDimension * 0.6f

private val GLOW = Color(0xFF262341)
