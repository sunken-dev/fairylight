package fairylight.sunken.dev.ui.team

import fairylight.sunken.dev.ui.common.StickyBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar

/**
 * A full-screen step for quick team actions: everything fits on one screen, and the one action
 * that matters is a large button at the bottom that the keyboard never hides. In a short window
 * with the keyboard up that bar would leave no room for the fields, so the button follows them in
 * the scrolling content there instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActionSheet(
    title: String,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // In a short window (a phone held sideways) a lower title bar leaves the keyboard room for a field with its label.
        val short = LocalWindowInfo.current.containerDpSize.height < SHORT_WINDOW_HEIGHT
        val actionInContent = short && WindowInsets.isImeVisible
        val action = @Composable { Button(onClick = onAction, enabled = actionEnabled, modifier = Modifier.fillMaxWidth()) { Text(actionLabel) } }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            topBar = {
                AppTopBar(
                    title = title,
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.bulb_confirm_cancel)) }
                    },
                    height = if (short) SHORT_TITLE_BAR_HEIGHT else TopAppBarDefaults.TopAppBarExpandedHeight,
                )
            },
            bottomBar = {
                if (!actionInContent) StickyBar(aboveKeyboard = true, color = MaterialTheme.colorScheme.surfaceContainerHigh) { action() }
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
                if (actionInContent) action()
            }
        }
    }
}

/** Below this window height the sheet's title bar is lower. */
private val SHORT_WINDOW_HEIGHT = 600.dp

/** The title bar's height in a short window: room for its close button and title, no more. */
private val SHORT_TITLE_BAR_HEIGHT = 48.dp
