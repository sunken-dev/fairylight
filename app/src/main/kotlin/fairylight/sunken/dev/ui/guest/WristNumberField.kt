package fairylight.sunken.dev.ui.guest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.onFocusEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.focusOnShow

/** Optional wrist number or name after an alert, as the event asks; it never delays the alert itself. */
@Composable
fun WristNumberField(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    identity: GuestIdentity = GuestIdentity.WRIST_NUMBER,
    initial: String? = null,
) {
    var value by rememberSaveable { mutableStateOf(if (identity.allowsName) identity.limit(initial ?: "") else "") }
    val submit = { if (value.isNotBlank()) onSubmit(value) }
    val byName = identity.allowsName
    val (labelText, sendText) = when (identity) {
        GuestIdentity.NAME -> R.string.name_label to R.string.name_send
        GuestIdentity.WRIST_NUMBER -> R.string.wrist_label to R.string.wrist_send
        GuestIdentity.NAME_OR_NUMBER -> R.string.name_or_number_label to R.string.name_or_number_send
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = { input ->
                val allowed = if (byName) input.filterNot(Char::isISOControl) else input.filter(Char::isDigit)
                // Final cleaning happens on sending (GuestIdentity.limit); here only keep it short without halving a character.
                val end = if (allowed.length > identity.maxLength && Character.isHighSurrogate(allowed[identity.maxLength - 1])) identity.maxLength - 1 else identity.maxLength
                value = allowed.take(end)
            },
            label = { Text(stringResource(labelText)) },
            supportingText = { Text(stringResource(R.string.wrist_hint)) },
            singleLine = true,
            keyboardOptions = if (byName) {
                KeyboardOptions(keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Send)
            } else {
                KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Send)
            },
            keyboardActions = KeyboardActions(onSend = { submit() }),
            // Sending right next to the input stays visible while the keyboard covers the screen below.
            trailingIcon = {
                IconButton(onClick = submit, enabled = value.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(sendText))
                }
            },
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus().focusOnShow(),
        )
        FilledTonalButton(onClick = submit, enabled = value.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(sendText))
        }
    }
}

/** When the field gets focus, scrolls it (and what follows it) above the keyboard once that has opened. */
@Composable
private fun Modifier.bringIntoViewOnFocus(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    return this.bringIntoViewRequester(requester).onFocusEvent { state ->
        if (state.isFocused) {
            scope.launch {
                delay(KEYBOARD_SETTLE_MILLIS)
                requester.bringIntoView()
            }
        }
    }
}

private const val KEYBOARD_SETTLE_MILLIS = 300L
