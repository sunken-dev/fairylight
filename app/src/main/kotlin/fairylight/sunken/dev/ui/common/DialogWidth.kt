package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/** The [modifier] and [properties] to pass to a dialog together. */
class DialogWidth(val modifier: Modifier, val properties: DialogProperties)

/**
 * A dialog's width: in a window wider than tall (a phone held sideways) it takes most of the width,
 * so its content needs fewer lines in the little height there is; otherwise the platform's width.
 */
@Composable
fun dialogWidth(): DialogWidth {
    val window = LocalWindowInfo.current.containerDpSize
    return if (window.width > window.height) {
        DialogWidth(Modifier.widthIn(max = 840.dp).fillMaxWidth(0.85f), DialogProperties(usePlatformDefaultWidth = false))
    } else {
        DialogWidth(Modifier, DialogProperties())
    }
}
