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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R

/** Optional wrist number after an alert; it never delays the alert itself. */
@Composable
fun WristNumberField(onSubmit: (String) -> Unit, modifier: Modifier = Modifier) {
    var number by rememberSaveable { mutableStateOf("") }
    val submit = { if (number.isNotBlank()) onSubmit(number) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = number,
            onValueChange = { value -> number = value.filter(Char::isDigit).take(MAX_DIGITS) },
            label = { Text(stringResource(R.string.wrist_label)) },
            supportingText = { Text(stringResource(R.string.wrist_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        FilledTonalButton(onClick = submit, enabled = number.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.wrist_send))
        }
    }
}

private const val MAX_DIGITS = 6
