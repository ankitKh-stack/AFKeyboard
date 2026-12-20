package com.afkeyboard.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.afkeyboard.pipeline.ApiKeyCheckResult
import com.afkeyboard.pipeline.KeyCheckStatus
import com.afkeyboard.settings.ApiKeySettings
import kotlinx.coroutines.launch
import java.io.IOException
import java.security.GeneralSecurityException

@Composable
fun ApiKeysSection(settings: ApiKeySettings) {
    val scope = rememberCoroutineScope()
    // remember, not rememberSaveable: Android writes saved state to storage, and these are keys.
    var deepgram by remember { mutableStateOf("") }
    var groq by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ApiKeyCheckResult?>(null) }
    var message by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }

    LaunchedEffect(settings) {
        settings.load()?.let {
            deepgram = it.deepgram
            groq = it.groq
            message = "Your keys are saved."
        }
    }

    Text("API keys", style = MaterialTheme.typography.headlineSmall)
    Text("AFKeyboard uses your own Deepgram and Groq keys. They're checked, then saved encrypted on this phone.")
    KeyField("Deepgram key", deepgram, result?.deepgram, !checking) { deepgram = it; result = null; message = "" }
    KeyField("Groq key", groq, result?.groq, !checking) { groq = it; result = null; message = "" }
    Button(enabled = !checking, onClick = {
        checking = true
        result = null
        message = "Checking…"
        scope.launch {
            message = try {
                val checked = settings.checkAndSave(deepgram, groq)
                result = checked
                if (checked == ApiKeyCheckResult(KeyCheckStatus.ACCEPTED, KeyCheckStatus.ACCEPTED)) "Your keys are saved."
                else "Not saved. Both keys have to be accepted first."
            } catch (_: IOException) {
                "Couldn't save the keys on this phone."
            } catch (_: GeneralSecurityException) {
                "Couldn't save the keys on this phone."
            }
            checking = false
        }
    }) { Text("Check and save") }
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun KeyField(label: String, value: String, status: KeyCheckStatus?, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), enabled,
        label = { Text(label) },
        supportingText = status?.let { { Text(it.label) } },
        isError = status == KeyCheckStatus.REJECTED,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
    )
}

private val KeyCheckStatus.label
    get() = when (this) {
        KeyCheckStatus.ACCEPTED -> "Accepted"
        KeyCheckStatus.REJECTED -> "Wrong key"
        KeyCheckStatus.UNREACHABLE -> "Couldn't check. Check your internet and try again."
    }
