package fairylight.sunken.dev.ui.guest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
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

/** Optional wrist number or name after an alert, as the event asks; it never delays the alert itself. */
@Composable
fun WristNumberField(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    identity: GuestIdentity = GuestIdentity.WRIST_NUMBER,
    initial: String? = null,
) {
    var value by rememberSaveable { mutableStateOf(if (identity == GuestIdentity.NAME) identity.limit(initial ?: "") else "") }
    val submit = { if (value.isNotBlank()) onSubmit(value) }
    val byName = identity == GuestIdentity.NAME
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = { input ->
                val allowed = if (byName) input.filterNot(Char::isISOControl) else input.filter(Char::isDigit)
                // Final cleaning happens on sending (GuestIdentity.limit); here only keep it short without halving a character.
                val end = if (allowed.length > identity.maxLength && Character.isHighSurrogate(allowed[identity.maxLength - 1])) identity.maxLength - 1 else identity.maxLength
                value = allowed.take(end)
            },
            label = { Text(stringResource(if (byName) R.string.name_label else R.string.wrist_label)) },
            supportingText = { Text(stringResource(R.string.wrist_hint)) },
            singleLine = true,
            keyboardOptions = if (byName) {
                KeyboardOptions(keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Send)
            } else {
                KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Send)
            },
            keyboardActions = KeyboardActions(onSend = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        FilledTonalButton(onClick = submit, enabled = value.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (byName) R.string.name_send else R.string.wrist_send))
        }
    }
}
