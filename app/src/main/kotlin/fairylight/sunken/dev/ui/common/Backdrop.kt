package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF262341), Night),
                    radius = 1_400f,
                    center = androidx.compose.ui.geometry.Offset(540f, 0f),
                ),
            ),
    ) { content() }
}
