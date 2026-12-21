package com.afkeyboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.afkeyboard.pipeline.ApiKeyCheckResult
import com.afkeyboard.pipeline.KeyCheckStatus
import com.afkeyboard.settings.ApiKeySettings
import com.afkeyboard.settings.AppSettings
import com.afkeyboard.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    apiKeySettings: ApiKeySettings,
    settingsStore: SettingsStore,
    onKeysSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAFColors.current
    val scope = rememberCoroutineScope()

    // remember, not rememberSaveable: Android writes saved state to storage, and these are keys.
    var deepgram by remember { mutableStateOf("") }
    var groq by remember { mutableStateOf("") }
    var checkResult by remember { mutableStateOf<ApiKeyCheckResult?>(null) }
    var keyBanner by remember { mutableStateOf<Pair<String, BannerKind>?>(null) }
    var checking by remember { mutableStateOf(false) }

    var appSettings by remember { mutableStateOf(AppSettings.DEFAULT) }
    var settingsLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(apiKeySettings, settingsStore) {
        apiKeySettings.load()?.let {
            deepgram = it.deepgram
            groq = it.groq
            keyBanner = "Your keys are saved." to BannerKind.SUCCESS
        }
        appSettings = withContext(Dispatchers.IO) { settingsStore.load() }
        settingsLoaded = true
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.primaryInk,
            modifier = Modifier.semantics { heading() },
        )

        AFCard {
            Text(
                text = "API keys",
                style = MaterialTheme.typography.titleMedium,
                color = colors.primaryInk,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "AFKeyboard uses your own Deepgram and Groq keys. Both are checked before saving, then stored encrypted on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText,
            )
            KeyField(
                label = "Deepgram key",
                value = deepgram,
                status = checkResult?.deepgram,
                enabled = !checking,
                onChange = { deepgram = it; checkResult = null; keyBanner = null },
            )
            KeyField(
                label = "Groq key",
                value = groq,
                status = checkResult?.groq,
                enabled = !checking,
                onChange = { groq = it; checkResult = null; keyBanner = null },
            )
            AFPrimaryButton(
                text = if (checking) "Checking…" else "Check and save",
                enabled = !checking,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    checking = true
                    checkResult = null
                    keyBanner = "Checking keys…" to BannerKind.NOTE
                    scope.launch {
                        keyBanner = try {
                            val checked = apiKeySettings.checkAndSave(deepgram, groq)
                            checkResult = checked
                            if (checked.accepted) {
                                onKeysSaved()
                                "Your keys are saved." to BannerKind.SUCCESS
                            } else {
                                "Not saved. Both keys have to be accepted first." to BannerKind.ERROR
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) { // storage or Android Keystore
                            "Couldn't save the keys on this phone." to BannerKind.ERROR
                        }
                        checking = false
                    }
                },
            )
            keyBanner?.let { (message, kind) ->
                AFBanner(text = message, kind = kind)
            }
        }

        AFCard {
            Text(
                text = "Feedback",
                style = MaterialTheme.typography.titleMedium,
                color = colors.primaryInk,
                modifier = Modifier.semantics { heading() },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(
                        value = appSettings.vibrationEnabled,
                        enabled = settingsLoaded,
                        role = Role.Switch,
                        onValueChange = { enabled ->
                            val updated = appSettings.copy(vibrationEnabled = enabled)
                            appSettings = updated
                            scope.launch(Dispatchers.IO) {
                                try {
                                    settingsStore.save(updated)
                                } catch (_: Exception) {
                                    // Unwritable storage leaves the UI in sync with the attempt without crashing.
                                }
                            }
                        },
                    ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Vibrate when listening",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.primaryInk,
                    )
                    Text(
                        text = "Short vibration once the microphone is listening. Applies to your next Dictation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedText,
                    )
                }
                Switch(
                    checked = appSettings.vibrationEnabled,
                    onCheckedChange = null,
                    enabled = settingsLoaded,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.primaryButtonForeground,
                        checkedTrackColor = colors.primaryButtonBackground,
                        uncheckedThumbColor = colors.mutedText,
                        uncheckedTrackColor = colors.windowBackground,
                        uncheckedBorderColor = colors.windowBorder,
                    ),
                )
            }
        }
    }
}

@Composable
private fun KeyField(
    label: String,
    value: String,
    status: KeyCheckStatus?,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    val colors = LocalAFColors.current
    val isError = status == KeyCheckStatus.REJECTED
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        supportingText = status?.let { { Text(it.label) } },
        isError = isError,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.inputBackground,
            unfocusedContainerColor = colors.inputBackground,
            focusedBorderColor = colors.primaryInk,
            unfocusedBorderColor = colors.inputBorder,
            errorBorderColor = colors.errorBorder,
            errorSupportingTextColor = colors.errorForeground,
            errorLabelColor = colors.errorForeground,
        ),
    )
}

private val KeyCheckStatus.label
    get() = when (this) {
        KeyCheckStatus.ACCEPTED -> "Accepted"
        KeyCheckStatus.REJECTED -> "Wrong key"
        KeyCheckStatus.UNREACHABLE -> "Couldn't check. Check your internet and try again."
    }
