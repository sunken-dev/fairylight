package fairylight.sunken.dev.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.android.awaitFrame

/** The field to fill in first gets the cursor and the keyboard as soon as it is shown. */
@Composable
fun Modifier.focusOnShow(): Modifier {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(requester) {
        // The field must be laid out (and a dialog's window attached) before it can take focus.
        awaitFrame()
        requester.requestFocus()
        keyboard?.show()
    }
    return this.focusRequester(requester)
}
