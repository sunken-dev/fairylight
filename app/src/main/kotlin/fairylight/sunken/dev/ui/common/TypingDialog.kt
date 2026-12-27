package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/**
 * Looks like an AlertDialog, but stays between the status bar and the keyboard by itself: otherwise Android moves the whole window to show the field, and again with every key.
 * Typing in a short window (a phone held sideways), the title goes and the [buttons] follow the [content] in
 * its scrolling part, so there is room for the field.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TypingDialog(title: String, onDismiss: () -> Unit, buttons: @Composable () -> Unit, content: @Composable () -> Unit) {
    val width = dialogWidth()
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.safeDrawingPadding().then(width.modifier),
        properties = DialogProperties(usePlatformDefaultWidth = width.properties.usePlatformDefaultWidth, decorFitsSystemWindows = false),
    ) {
        val cramped = LocalWindowInfo.current.containerDpSize.height < SHORT_WINDOW_HEIGHT && WindowInsets.isImeVisible
        val buttonRow = @Composable {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { buttons() }
        }
        Surface(shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor, tonalElevation = AlertDialogDefaults.TonalElevation) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = if (cramped) 8.dp else 24.dp)) {
                if (!cramped) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = AlertDialogDefaults.titleContentColor, modifier = Modifier.padding(bottom = 16.dp))
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    CompositionLocalProvider(
                        LocalContentColor provides AlertDialogDefaults.textContentColor,
                        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                        content = content,
                    )
                    if (cramped) buttonRow()
                }
                if (!cramped) Box(Modifier.padding(top = 24.dp)) { buttonRow() }
            }
        }
    }
}

/** Below this window height the keyboard leaves no room for title, field and buttons at once. */
private val SHORT_WINDOW_HEIGHT = 600.dp
