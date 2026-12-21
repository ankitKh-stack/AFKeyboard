package com.afkeyboard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.afkeyboard.R
import com.afkeyboard.bubble.PhoneMicrophone
import com.afkeyboard.pipeline.ApiKeyCheckResult
import com.afkeyboard.pipeline.KeyCheckStatus
import com.afkeyboard.pipeline.Keyterms
import com.afkeyboard.settings.ApiKeySettings
import com.afkeyboard.settings.VocabularyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

enum class SetupStep {
    KEYS,
    MICROPHONE,
    ACCESSIBILITY,
    VOCABULARY,
    PRACTICE,
}

fun shouldOpenSetup(
    setupCompleted: Boolean,
    hasKeys: Boolean,
    microphoneOn: Boolean,
    accessibilityOn: Boolean,
): Boolean = !setupCompleted || !hasKeys || !microphoneOn || !accessibilityOn

fun initialSetupStep(
    hasKeys: Boolean,
    microphoneOn: Boolean,
    accessibilityOn: Boolean,
): SetupStep = when {
    !hasKeys -> SetupStep.KEYS
    !microphoneOn -> SetupStep.MICROPHONE
    !accessibilityOn -> SetupStep.ACCESSIBILITY
    else -> SetupStep.VOCABULARY
}

@Composable
fun SetupScreen(
    initialStep: SetupStep,
    apiKeySettings: ApiKeySettings,
    vocabularyStore: VocabularyStore,
    hasKeys: Boolean,
    microphoneOn: Boolean,
    microphonePermanentlyDenied: Boolean,
    accessibilityOn: Boolean,
    activityResumed: Boolean,
    onKeysSaved: () -> Unit,
    onRequestMicrophone: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onFinishSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAFColors.current
    var step by rememberSaveable { mutableStateOf(initialStep) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = colors.windowBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SetupProgress(step = step)

            when (step) {
                SetupStep.KEYS -> KeysSetupStep(
                    apiKeySettings = apiKeySettings,
                    onContinue = {
                        onKeysSaved()
                        step = SetupStep.MICROPHONE
                    },
                )
                SetupStep.MICROPHONE -> MicrophoneSetupStep(
                    microphoneOn = microphoneOn,
                    permanentlyDenied = microphonePermanentlyDenied,
                    activityResumed = activityResumed,
                    onRequestMicrophone = onRequestMicrophone,
                    onOpenAppSettings = onOpenAppSettings,
                    onBack = { step = SetupStep.KEYS },
                    onContinue = { step = SetupStep.ACCESSIBILITY },
                )
                SetupStep.ACCESSIBILITY -> AccessibilitySetupStep(
                    accessibilityOn = accessibilityOn,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onBack = { step = SetupStep.MICROPHONE },
                    onContinue = { step = SetupStep.VOCABULARY },
                )
                SetupStep.VOCABULARY -> VocabularySetupStep(
                    vocabularyStore = vocabularyStore,
                    onBack = { step = SetupStep.ACCESSIBILITY },
                    onContinue = { step = SetupStep.PRACTICE },
                    onSkip = { step = SetupStep.PRACTICE },
                )
                SetupStep.PRACTICE -> PracticeSetupStep(
                    ready = hasKeys && microphoneOn && accessibilityOn,
                    onBack = { step = SetupStep.VOCABULARY },
                    onFinish = onFinishSetup,
                )
            }
        }
    }
}

@Composable
private fun SetupProgress(step: SetupStep) {
    val colors = LocalAFColors.current
    val total = SetupStep.entries.size
    val current = step.ordinal + 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "Setup step $current of $total"
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Step $current of $total",
            style = MaterialTheme.typography.labelMedium,
            color = colors.mutedText,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (index in 0 until total) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .background(
                            color = if (index <= step.ordinal) colors.primaryInk else colors.windowBorder,
                            shape = RoundedCornerShape(999.dp),
                        ),
                )
            }
        }
    }
}

@Composable
private fun KeysSetupStep(
    apiKeySettings: ApiKeySettings,
    onContinue: () -> Unit,
) {
    val colors = LocalAFColors.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    // remember, not rememberSaveable: Android writes saved state to storage, and these are keys.
    var deepgram by remember { mutableStateOf("") }
    var groq by remember { mutableStateOf("") }
    var checkResult by remember { mutableStateOf<ApiKeyCheckResult?>(null) }
    var banner by remember { mutableStateOf<BannerMessage?>(null) }
    var checking by remember { mutableStateOf(false) }

    LaunchedEffect(apiKeySettings) {
        apiKeySettings.load()?.let {
            deepgram = it.deepgram
            groq = it.groq
        }
    }

    Text(
        text = "Connect your two API keys",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.primaryInk,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = "AFKeyboard has no server of its own. Your speech goes directly to Deepgram to turn it into text, and that text goes to Groq to clean it up.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.mutedText,
    )

    AFCard {
        ProviderKeyBlock(
            title = "1. Deepgram key",
            linkLabel = "Get key at console.deepgram.com",
            steps = "Sign up, open API Keys, create a key, then copy it and paste it here.",
            fieldLabel = "Deepgram key",
            value = deepgram,
            status = checkResult?.deepgram,
            enabled = !checking,
            onOpenLink = { uriHandler.openUri("https://console.deepgram.com/") },
            onChange = { deepgram = it; checkResult = null; banner = null },
        )
    }

    AFCard {
        ProviderKeyBlock(
            title = "2. Groq key",
            linkLabel = "Get key at console.groq.com",
            steps = "Sign up, open API Keys, create a key, then copy it and paste it here.",
            fieldLabel = "Groq key",
            value = groq,
            status = checkResult?.groq,
            enabled = !checking,
            onOpenLink = { uriHandler.openUri("https://console.groq.com/keys") },
            onChange = { groq = it; checkResult = null; banner = null },
        )
    }

    Text(
        text = "Stored encrypted on this phone and excluded from cloud backups. Each key is only sent to its own service.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.mutedText,
    )

    banner?.let { AFBanner(it) }

    AFPrimaryButton(
        text = if (checking) "Checking keys…" else "Check keys & continue",
        enabled = !checking,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            checking = true
            checkResult = null
            banner = BannerMessage("Checking both keys…", BannerKind.NOTE)
            scope.launch {
                try {
                    val checked = apiKeySettings.checkAndSave(deepgram, groq)
                    checkResult = checked
                    if (checked.accepted) {
                        banner = null
                        checking = false
                        onContinue()
                        return@launch
                    } else {
                        banner = BannerMessage("Both keys need to be accepted before continuing.", BannerKind.ERROR)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    banner = BannerMessage("Couldn't save the keys on this phone.", BannerKind.ERROR)
                }
                checking = false
            }
        },
    )
}

@Composable
private fun ProviderKeyBlock(
    title: String,
    linkLabel: String,
    steps: String,
    fieldLabel: String,
    value: String,
    status: KeyCheckStatus?,
    enabled: Boolean,
    onOpenLink: () -> Unit,
    onChange: (String) -> Unit,
) {
    val colors = LocalAFColors.current
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = colors.primaryInk,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = steps,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.mutedText,
    )
    TextButton(
        onClick = onOpenLink,
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Text(
            text = linkLabel,
            style = MaterialTheme.typography.labelLarge,
            color = colors.primaryInk,
        )
    }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(fieldLabel) },
        supportingText = status?.let { { Text(it.setupLabel) } },
        isError = status == KeyCheckStatus.REJECTED,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        colors = afTextFieldColors(),
    )
}

@Composable
private fun MicrophoneSetupStep(
    microphoneOn: Boolean,
    permanentlyDenied: Boolean,
    activityResumed: Boolean,
    onRequestMicrophone: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val colors = LocalAFColors.current
    var level by remember { mutableFloatStateOf(0f) }
    var heardSound by remember { mutableStateOf(false) }
    var micError by remember { mutableStateOf(false) }

    LaunchedEffect(microphoneOn, activityResumed) {
        if (!microphoneOn || !activityResumed) {
            level = 0f
            return@LaunchedEffect
        }
        micError = false
        try {
            PhoneMicrophone.listen().collect { chunk ->
                var maxAbs = 0
                for (sample in chunk) {
                    val v = abs(sample.toInt())
                    if (v > maxAbs) maxAbs = v
                }
                if (maxAbs > 200) heardSound = true
                // Speech on phones often peaks around 0.02–0.06; sqrt curve makes normal speech clearly visible.
                val normalized = (maxAbs / 32768f / 0.12f).coerceIn(0f, 1f)
                level = sqrt(normalized)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            level = 0f
            micError = true
        }
    }

    Text(
        text = "Allow microphone access",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.primaryInk,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = "AFKeyboard needs the microphone to hear you when you dictate. The microphone only opens while you trigger a Dictation — never in the background.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.mutedText,
    )

    AFCard {
        if (!microphoneOn) {
            Text(
                text = if (permanentlyDenied) "Microphone permission is turned off" else "Microphone permission",
                style = MaterialTheme.typography.titleMedium,
                color = colors.primaryInk,
                modifier = Modifier.semantics { heading() },
            )
            if (permanentlyDenied) {
                AFBanner(
                    BannerMessage(
                        "Android won't ask again. Open App settings → Permissions → Microphone and choose Allow only while using the app.",
                        BannerKind.NOTE,
                    ),
                )
                AFPrimaryButton(
                    text = "Open app settings",
                    onClick = onOpenAppSettings,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    text = "Tap below and choose Allow while using the app when Android asks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                )
                AFPrimaryButton(
                    text = "Allow microphone",
                    onClick = onRequestMicrophone,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Microphone level",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primaryInk,
                    modifier = Modifier.semantics { heading() },
                )
                AFBadge(
                    text = if (heardSound) "Hearing you" else "Say a few words",
                    kind = if (heardSound) BannerKind.SUCCESS else BannerKind.NOTE,
                )
            }
            Text(
                text = "Say a few words — the meter should move as you speak.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText,
            )
            MicrophoneLevelMeter(level = level)
            if (micError) {
                AFBanner(
                    BannerMessage(
                        "Couldn't read the microphone right now. Check that no other app is using it.",
                        BannerKind.ERROR,
                    ),
                )
            }
        }
    }

    AFPrimaryButton(
        text = "Continue",
        enabled = microphoneOn,
        onClick = onContinue,
        modifier = Modifier.fillMaxWidth(),
    )
    AFSecondaryButton(
        text = "Back",
        onClick = onBack,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MicrophoneLevelMeter(level: Float) {
    val colors = LocalAFColors.current
    val bars = 16
    val lit = (level * bars).toInt().coerceIn(0, bars)
    val percent = (level * 100).toInt().coerceIn(0, 100)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Microphone input level $percent percent" },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (i in 0 until bars) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(14.dp)
                    .background(
                        color = if (i < lit) colors.successForeground else colors.windowBorder,
                        shape = RoundedCornerShape(4.dp),
                    ),
            )
        }
    }
}

@Composable
private fun AccessibilitySetupStep(
    accessibilityOn: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val colors = LocalAFColors.current
    var agreed by rememberSaveable { mutableStateOf(accessibilityOn) }

    Text(
        text = "Turn on the accessibility service",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.primaryInk,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = "AFKeyboard keeps your normal keyboard and floats a small dictation bubble beside it. Android requires its accessibility service for that.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.mutedText,
    )

    AFCard {
        Text(
            text = "What it IS used for",
            style = MaterialTheme.typography.titleMedium,
            color = colors.primaryInk,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.accessibility_use),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.mutedText,
        )

        Text(
            text = "What it is NOT used for",
            style = MaterialTheme.typography.titleMedium,
            color = colors.primaryInk,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = "AFKeyboard never reads other apps' screen content, never appears on password fields, and never watches what you type.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.mutedText,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = colors.windowBackground,
            border = BorderStroke(1.dp, colors.windowBorder),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(
                        value = agreed || accessibilityOn,
                        enabled = !accessibilityOn,
                        role = Role.Checkbox,
                        onValueChange = { agreed = it },
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = agreed || accessibilityOn,
                    onCheckedChange = null,
                    enabled = !accessibilityOn,
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.primaryButtonBackground,
                        checkmarkColor = colors.primaryButtonForeground,
                        uncheckedColor = colors.mutedText,
                    ),
                )
                Text(
                    text = "I understand and agree to turn on the AFKeyboard accessibility service.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.primaryInk,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (accessibilityOn) {
            AFBanner(BannerMessage("Accessibility service is on.", BannerKind.SUCCESS))
        } else {
            AFPrimaryButton(
                text = "Open Accessibility settings",
                enabled = agreed,
                onClick = onOpenAccessibilitySettings,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Find AFKeyboard under Installed apps, turn it on, then return here.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedText,
            )
        }
    }

    AFPrimaryButton(
        text = "Continue",
        enabled = accessibilityOn,
        onClick = onContinue,
        modifier = Modifier.fillMaxWidth(),
    )
    AFSecondaryButton(
        text = "Back",
        onClick = onBack,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun VocabularySetupStep(
    vocabularyStore: VocabularyStore,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onSkip: () -> Unit,
) {
    val colors = LocalAFColors.current
    val scope = rememberCoroutineScope()

    var text by rememberSaveable { mutableStateOf("") }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(vocabularyStore) {
        if (!loaded) {
            val saved = withContext(Dispatchers.IO) { vocabularyStore.read() }
            text = saved?.joinToString("\n").orEmpty()
            loaded = true
        }
    }

    val terms = remember(text) { Keyterms.parse(text) }
    val used = remember(terms) { Keyterms.tokenCount(terms) }
    val over = remember(terms) { Keyterms.tokensOverLimit(terms) }

    Text(
        text = "Add a few words you use often",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.primaryInk,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = "Your name, teammates, or jargon — one per line. Optional; you can edit your Vocabulary anytime.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.mutedText,
    )

    AFCard {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                saveError = null
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = loaded && !saving,
            label = { Text("Vocabulary list") },
            placeholder = { Text("Groq\nSiobhán O'Neill\nAFKeyboard") },
            isError = over > 0,
            minLines = 5,
            maxLines = 10,
            colors = afTextFieldColors(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${terms.size} ${if (terms.size == 1) "term" else "terms"}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedText,
            )
            Text(
                text = "$used / ${Keyterms.MAX_TOKENS}",
                style = MaterialTheme.typography.labelMedium,
                color = if (over > 0) colors.errorForeground else colors.mutedText,
                modifier = Modifier.semantics {
                    contentDescription = "$used of ${Keyterms.MAX_TOKENS} limit used"
                },
            )
        }

        if (over > 0) {
            AFBanner(
                BannerMessage(
                    "List is too long to save. Remove about $over characters so speech recognition stays reliable.",
                    BannerKind.ERROR,
                ),
            )
        } else if (saveError != null) {
            AFBanner(BannerMessage(saveError!!, BannerKind.ERROR))
        }
    }

    AFPrimaryButton(
        text = if (saving) "Saving…" else "Save & continue",
        enabled = loaded && !saving && over == 0,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            saving = true
            saveError = null
            scope.launch {
                try {
                    val rejectedOver = withContext(Dispatchers.IO) { vocabularyStore.save(text) }
                    if (rejectedOver > 0) {
                        saveError = "List is too long to save. Remove about $rejectedOver characters."
                    } else {
                        saving = false
                        onContinue()
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    saveError = "Not saved. Couldn't write the Vocabulary file."
                }
                saving = false
            }
        },
    )
    AFSecondaryButton(
        text = "Skip for now",
        enabled = !saving,
        onClick = onSkip,
        modifier = Modifier.fillMaxWidth(),
    )
    AFSecondaryButton(
        text = "Back",
        enabled = !saving,
        onClick = onBack,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PracticeSetupStep(
    ready: Boolean,
    onBack: () -> Unit,
    onFinish: () -> Unit,
) {
    val colors = LocalAFColors.current
    var practiceText by rememberSaveable { mutableStateOf("") }

    Text(
        text = "Try a practice Dictation",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.primaryInk,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = "Tap the box below to open your keyboard. Hold the floating bubble, say a sentence, and let go — or tap it once for Hands-free.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.mutedText,
    )

    AFCard {
        if (!ready) {
            AFBanner(
                BannerMessage(
                    "A key or permission was turned off. Go back to finish it before testing the bubble.",
                    BannerKind.ERROR,
                ),
            )
        }
        OutlinedTextField(
            value = practiceText,
            onValueChange = { practiceText = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Practice Dictation") },
            placeholder = { Text("Tap here, then hold the floating bubble and speak…") },
            minLines = 4,
            maxLines = 8,
            colors = afTextFieldColors(),
        )
        if (practiceText.isNotBlank()) {
            AFBanner(BannerMessage("Nice — you're ready to dictate anywhere.", BannerKind.SUCCESS))
        }
    }

    AFPrimaryButton(
        text = "Finish setup",
        onClick = onFinish,
        modifier = Modifier.fillMaxWidth(),
    )
    AFSecondaryButton(
        text = "Back",
        onClick = onBack,
        modifier = Modifier.fillMaxWidth(),
    )
}

private val KeyCheckStatus.setupLabel
    get() = when (this) {
        KeyCheckStatus.ACCEPTED -> "Accepted"
        KeyCheckStatus.REJECTED -> "Wrong key"
        KeyCheckStatus.UNREACHABLE -> "Couldn't check. Check your internet and try again."
    }
