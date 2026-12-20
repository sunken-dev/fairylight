package fairylight.sunken.dev.ui.setup

import fairylight.sunken.dev.ui.common.StickyBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import fairylight.sunken.dev.ui.common.BigButton
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.common.CenteredColumn
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.navigationBarsPadding
import fairylight.sunken.dev.ui.common.IconBadge
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.testTag
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.setup.VendorFamily

/**
 * The setup guide (plan: setup guide): one page per step with a title, one sentence and one main
 * button. It opens on [current], the first step still to do, and follows it as steps get done.
 * Swiping sideways shows the other steps, each marked done or still to do; only [current] offers
 * its buttons, the others lead back to it; once every step is done, each page offers to continue.
 * "You're ready" is the last page once reached and always shows as done; it is not a
 * step, so the step count and the dots never include it.
 */
@Composable
fun SetupGuideContent(
    steps: List<SetupStep>,
    current: SetupStep,
    done: Set<SetupStep>,
    permissionsPermanentlyDenied: Boolean,
    vendor: VendorFamily,
    onPrimary: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opened on top of another screen (Settings, a warning's Fix): a back arrow leads there. */
    onBack: (() -> Unit)? = null,
) {
    val pages = remember(steps, current) { if (current == SetupStep.READY) steps else steps - SetupStep.READY }
    val currentPage = pages.indexOf(current).coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = currentPage) { pages.size }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val turnTo = { page: Int ->
        scope.launch { if (reducedMotion) pager.scrollToPage(page) else pager.animateScrollToPage(page) }
    }
    // When a step gets done, the guide moves on to the next one, wherever the pages were.
    var followedPage by rememberSaveable { mutableIntStateOf(currentPage) }
    LaunchedEffect(currentPage) {
        if (currentPage != followedPage) {
            followedPage = currentPage
            turnTo(currentPage)
        }
    }
    // The page a swipe ended on: the step count and the bottom button do not change mid-drag.
    val inView = pages[pager.settledPage.coerceIn(pages.indices)]
    val stepCount = steps.count { it != SetupStep.READY }
    val previousLabel = stringResource(R.string.setup_previous_step)
    val nextLabel = stringResource(R.string.setup_next_step)
    // Same frame as the other screens: title bar with the progress right under it, the step in
    // the middle, and its buttons at the bottom.
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        topBar = {
            Column {
                AppTopBar(
                    title = stringResource(R.string.settings_setup),
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back)) }
                        }
                    },
                )
                Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StepDots(pages - SetupStep.READY, inView = pager.currentPage, done)
                    // Screen readers turn the pages from here, as swiping does, and hear the step they land on.
                    val count = if (inView == SetupStep.READY) {
                        stringResource(R.string.setup_all_steps_done)
                    } else {
                        stringResource(R.string.setup_step_of, pages.indexOf(inView) + 1, stepCount)
                    }
                    val title = stringResource(stepContent(inView, permissionsPermanentlyDenied).title)
                    Text(
                        count,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics {
                            contentDescription = "$count, $title"
                            liveRegion = LiveRegionMode.Polite
                            customActions = buildList {
                                if (pager.currentPage > 0) add(CustomAccessibilityAction(previousLabel) { turnTo(pager.currentPage - 1); true })
                                if (pager.currentPage < pages.lastIndex) add(CustomAccessibilityAction(nextLabel) { turnTo(pager.currentPage + 1); true })
                            }
                        },
                    )
                }
            }
        },
        bottomBar = {
            StickyBar {
                when {
                    inView != current && current != SetupStep.READY ->
                        BigButton(stringResource(R.string.setup_go_to_step, steps.indexOf(current) + 1), { turnTo(currentPage) })
                    current == SetupStep.PERMISSIONS && permissionsPermanentlyDenied ->
                        BigButton(stringResource(R.string.setup_open_app_settings), onOpenAppSettings)
                    else -> BigButton(stringResource(stepContent(current, permissionsPermanentlyDenied).action), onPrimary)
                }
            }
        },
    ) { padding ->
        HorizontalPager(pager, Modifier.padding(padding).fillMaxSize().testTag(PAGES)) { page ->
            val step = pages[page]
            StepPage(step, done = step in done || step == SetupStep.READY, permissionsPermanentlyDenied, vendor) {
                // On the page, not in the bar, so the bar keeps its height on every page.
                if (step == SetupStep.VENDOR && step == current) {
                    OutlinedButton(onClick = onOpenAppSettings, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.setup_open_app_settings))
                    }
                    TextButton(onClick = onOpenHelp) { Text(stringResource(R.string.setup_vendor_help)) }
                }
            }
        }
    }
}

/**
 * One step's page, centred both ways; scrolls when the text does not fit (long texts, large fonts).
 * Wider than tall (held sideways), the icon sits beside the text, so the text keeps the height.
 */
@Composable
private fun StepPage(
    step: SetupStep,
    done: Boolean,
    permissionsPermanentlyDenied: Boolean,
    vendor: VendorFamily,
    actions: @Composable ColumnScope.() -> Unit,
) {
    val content = stepContent(step, permissionsPermanentlyDenied)
    val icon = @Composable {
        IconBadge(
            content.icon,
            container = MaterialTheme.colorScheme.primaryContainer,
            content = MaterialTheme.colorScheme.primary,
            size = 72.dp,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                icon()
                CenteredColumn(Modifier.weight(1f, fill = false).widthIn(max = 560.dp), spacing = 12.dp, padding = 16.dp) {
                    StepText(step, content, done, vendor, actions)
                }
            }
        } else {
            CenteredColumn(spacing = 16.dp) {
                icon()
                StepText(step, content, done, vendor, actions)
            }
        }
    }
}

@Composable
private fun ColumnScope.StepText(
    step: SetupStep,
    content: StepContent,
    done: Boolean,
    vendor: VendorFamily,
    actions: @Composable ColumnScope.() -> Unit,
) {
    Text(
        stringResource(content.title),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() },
    )
    StepState(done)
    Text(
        stringResource(content.text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    if (step == SetupStep.VENDOR) VendorInstructions(vendor)
    actions()
}

/**
 * One dot per page, filled once its step is done; the page in view is drawn wide and follows the
 * finger. Shows at a glance that the guide can be swiped. Hidden from screen readers: the step count
 * and each page say the same in words.
 */
@Composable
private fun StepDots(pages: List<SetupStep>, inView: Int, done: Set<SetupStep>) {
    val doneColor = MaterialTheme.colorScheme.primary
    val toDoColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        pages.forEachIndexed { page, step ->
            Box(
                Modifier
                    .size(width = if (page == inView) 24.dp else 8.dp, height = 8.dp)
                    .then(if (step in done) Modifier.background(doneColor, CircleShape) else Modifier.border(1.5.dp, toDoColor, CircleShape)),
            )
        }
    }
}

/** "Done" with a tick, or "Still to do". */
@Composable
private fun StepState(done: Boolean) {
    val color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (done) Icon(Icons.Filled.Check, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(
            stringResource(if (done) R.string.setup_step_done else R.string.setup_step_to_do),
            style = MaterialTheme.typography.labelLarge,
            color = color,
        )
    }
}

@Composable
private fun VendorInstructions(vendor: VendorFamily) {
    val path = when (vendor) {
        VendorFamily.SAMSUNG -> R.string.vendor_samsung
        VendorFamily.XIAOMI -> R.string.vendor_xiaomi
        VendorFamily.HUAWEI -> R.string.vendor_huawei
        VendorFamily.OPPO -> R.string.vendor_oppo
        VendorFamily.VIVO -> R.string.vendor_vivo
        VendorFamily.OTHER -> R.string.vendor_other
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Text(stringResource(path), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
    }
}

internal const val PAGES = "setup_pages"

private class StepContent(val icon: ImageVector, val title: Int, val text: Int, val action: Int)

@Composable
private fun stepContent(step: SetupStep, permanentlyDenied: Boolean): StepContent = when (step) {
    SetupStep.PERMISSIONS -> StepContent(
        Icons.Filled.Lock,
        R.string.setup_permissions_title,
        if (permanentlyDenied) R.string.setup_permissions_denied else R.string.setup_permissions_text,
        R.string.setup_permissions_action,
    )
    SetupStep.LOCATION -> StepContent(Icons.Filled.LocationOn, R.string.setup_location_title, R.string.setup_location_text, R.string.setup_location_action)
    SetupStep.BLUETOOTH -> StepContent(ImageVector.vectorResource(R.drawable.ic_bluetooth), R.string.setup_bluetooth_title, R.string.setup_bluetooth_text, R.string.setup_bluetooth_action)
    SetupStep.BATTERY -> StepContent(ImageVector.vectorResource(R.drawable.ic_battery), R.string.setup_battery_title, R.string.setup_battery_text, R.string.setup_battery_action)
    SetupStep.VENDOR -> StepContent(Icons.Filled.Settings, R.string.setup_vendor_title, R.string.setup_vendor_text, R.string.setup_vendor_action)
    SetupStep.READY -> StepContent(Icons.Filled.CheckCircle, R.string.setup_ready_title, R.string.setup_ready_text, R.string.setup_ready_action)
}
