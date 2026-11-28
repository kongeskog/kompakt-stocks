package com.kongeskog.stocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.divider.HorizontalDividerMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.text_field.TextFieldMMD

/** Settings: one row per thing to set up. Only the Alpaca keys so far. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onAlpaca: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        AppBar("Settings", onBack)
        Row(
            Modifier.fillMaxWidth().height(72.dp).clickable(onClick = onAlpaca).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextMMD("Alpaca", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            // Says only whether there are keys; they are never shown outside their own page.
            TextMMD(if (Store.hasKeys) "Set" else "Not set", style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        }
        HorizontalDividerMMD(thickness = 1.dp)
    }
}

/**
 * Where the Alpaca key and secret are typed or pasted. It shows only what was entered here, never keys the
 * build came with. Saving empty fields goes back to the built-in keys, if there are any.
 */
@Composable
fun KeysScreen(onBack: () -> Unit) {
    var key by remember { mutableStateOf(Store.alpacaKey) }
    var secret by remember { mutableStateOf(Store.alpacaSecret) }
    val plain = KeyboardOptions(
        capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password,
    )
    Column(Modifier.fillMaxSize()) {
        AppBar("Alpaca", onBack)
        Column(Modifier.padding(16.dp)) {
            TextMMD("Key", style = MaterialTheme.typography.bodyLarge)
            TextFieldMMD(
                value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge, singleLine = true,
                keyboardOptions = plain.copy(imeAction = ImeAction.Next),
            )
            Spacer(Modifier.height(24.dp))
            TextMMD("Secret", style = MaterialTheme.typography.bodyLarge)
            TextFieldMMD(
                value = secret, onValueChange = { secret = it }, modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge, singleLine = true,
                keyboardOptions = plain.copy(imeAction = ImeAction.Done),
            )
            Spacer(Modifier.height(24.dp))
            OutlinedButtonMMD(
                onClick = {
                    Store.saveKeys(key, secret)
                    onBack()
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { TextMMD("Save", style = MaterialTheme.typography.bodyLarge) }
        }
    }
}
