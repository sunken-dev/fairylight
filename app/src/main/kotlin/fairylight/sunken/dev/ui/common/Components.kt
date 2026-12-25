package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.theme.Lavender
import kotlin.math.ceil

/** Colours for every top bar: transparent so the night backdrop shows through. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun transparentBarColors() = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)

/** Names the screen for screen readers, which announce it when the screen opens. */
fun Modifier.screenTitle(title: String): Modifier = semantics { paneTitle = title }

/** How high [style]'s line is laid out, in pixels: in proportion to its letters, as large text scales a bigger sp value less than a smaller one. */
fun Density.lineHeightPx(style: TextStyle): Float = ceil(style.fontSize.toPx() * (style.lineHeight.value / style.fontSize.value))

/** Transparent, centred top bar so the night backdrop shows through; it names the screen ([screenTitle]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    titleContent: @Composable () -> Unit = { Text(title, style = MaterialTheme.typography.titleLarge) },
    height: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
) {
    CenterAlignedTopAppBar(
        title = titleContent,
        navigationIcon = navigationIcon,
        actions = actions,
        expandedHeight = height,
        colors = transparentBarColors(),
        modifier = Modifier.screenTitle(title),
    )
}

/** The logo with a soft glow behind it (decorative: the screen's title names it). */
@Composable
fun GlowingLogo(modifier: Modifier = Modifier, width: Dp = 240.dp) {
    Box(
        modifier
            .size(width)
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(listOf(Lavender.copy(alpha = 0.28f), Color.Transparent)),
                    radius = size.minDimension / 1.6f,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.fillMaxWidth())
    }
}

/** Icon in a tinted circle, used to lead cards and list rows. */
@Composable
fun IconBadge(icon: ImageVector, container: Color, content: Color, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size).background(container, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.55f))
    }
}

/**
 * Scrollable column whose content sits in the vertical middle while it fits on screen, so
 * short screens are not top-heavy with an empty bottom half; longer content simply scrolls.
 */
@Composable
fun CenteredColumn(
    modifier: Modifier = Modifier,
    spacing: Dp = 20.dp,
    padding: Dp = 24.dp,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/**
 * A bar pinned under scrolling content (e.g. the main button of a screen): its own surface with a
 * hairline on top, so content visibly scrolls under it (Material 3 bottom-bar style).
 * [atScreenBottom]: keep clear of the system navigation bar (and of the keyboard, with [aboveKeyboard]).
 */
@Composable
fun StickyBar(
    modifier: Modifier = Modifier,
    atScreenBottom: Boolean = true,
    aboveKeyboard: Boolean = false,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    androidx.compose.material3.Surface(color = color, modifier = modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Column {
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            androidx.compose.foundation.layout.Column(
                Modifier
                    .then(if (atScreenBottom) Modifier.navigationBarsPadding() else Modifier)
                    .then(if (aboveKeyboard) Modifier.imePadding() else Modifier)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content,
            )
        }
    }
}

/** The one look of a section heading on every screen: small, in the accent colour, announced as a heading. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.semantics { heading() },
    )
}

/** Full-width primary action; same size as every other button, set apart only by its colour. */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier.fillMaxWidth()) { Text(text) }
}
