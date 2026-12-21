package com.afkeyboard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.afkeyboard.R
import com.afkeyboard.dictation.RecoveryState

@Composable
fun HomeScreen(
    hasKeys: Boolean?,
    microphoneOn: Boolean,
    accessibilityOn: Boolean,
    recovery: RecoveryState,
    recoveryBanner: BannerMessage?,
    problemDetailsCopied: Boolean,
    onOpenSettings: () -> Unit,
    onAllowMicrophone: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onRetryLast: () -> Unit,
    onCopyLast: () -> Unit,
    onCopyProblemDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAFColors.current
    val keysReady = hasKeys == true
    val ready = keysReady && microphoneOn && accessibilityOn

    AFScreenColumn(title = stringResource(R.string.app_name), modifier = modifier) {
        AFCard {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BrandKeycap(dimmed = hasKeys != null && !ready)

                if (hasKeys != null) {
                    AFBadge(
                        text = if (ready) "Ready" else "Setup needed",
                        kind = if (ready) BannerKind.SUCCESS else BannerKind.NOTE,
                    )

                    Text(
                        text = if (ready) "Hold it. Talk. Let go." else "Finish setup to start",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.primaryInk,
                        modifier = Modifier.semantics { heading() },
                    )

                    Text(
                        text = if (ready) {
                            "Open any text field and hold the floating bubble to dictate, or tap it once for Hands-free."
                        } else {
                            "AFKeyboard needs the items below before the floating bubble can appear."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedText,
                    )
                }
            }
        }

        if (hasKeys != null && !ready) {
            if (!keysReady) {
                MissingItemCard(
                    title = "API keys missing",
                    description = "Add your Deepgram and Groq keys in Settings so AFKeyboard can transcribe and clean up your speech.",
                    buttonLabel = "Add API keys",
                    onFix = onOpenSettings,
                )
            }
            if (!microphoneOn) {
                MissingItemCard(
                    title = "Microphone permission needed",
                    description = "AFKeyboard needs microphone access to hear you during a Dictation. The microphone only opens when you trigger it.",
                    buttonLabel = "Allow microphone",
                    onFix = onAllowMicrophone,
                )
            }
            if (!accessibilityOn) {
                MissingItemCard(
                    title = "Accessibility service is off",
                    description = stringResource(R.string.accessibility_use),
                    buttonLabel = "Turn on in Accessibility settings",
                    onFix = onOpenAccessibility,
                )
            }
        }

        if (hasKeys != null) {
            AFCard {
                Text(
                    text = "Last Dictation",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primaryInk,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "If a Dictation failed, retry it here and copy the text to paste wherever you need it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                )
                AFPrimaryButton(
                    text = if (recovery.retrying) "Retrying…" else "Retry last Dictation",
                    enabled = recovery.canRetry && !recovery.retrying,
                    onClick = onRetryLast,
                    modifier = Modifier.fillMaxWidth(),
                )
                AFSecondaryButton(
                    text = "Copy last Dictation",
                    enabled = recovery.canCopy && !recovery.retrying,
                    onClick = onCopyLast,
                    modifier = Modifier.fillMaxWidth(),
                )
                recoveryBanner?.let { AFBanner(it) }
            }

            AFCard {
                Text(
                    text = "Status",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primaryInk,
                    modifier = Modifier.semantics { heading() },
                )
                StatusRow(label = "API keys", ready = keysReady)
                StatusRow(label = "Microphone", ready = microphoneOn)
                StatusRow(label = "Accessibility service", ready = accessibilityOn)
            }

            AFCard {
                Text(
                    text = "Problem details",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primaryInk,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "Copies app version, Android version, phone model, and recent error codes. Never includes speech, text, Vocabulary, keys, or provider responses.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mutedText,
                )
                AFSecondaryButton(
                    text = "Copy problem details",
                    onClick = onCopyProblemDetails,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (problemDetailsCopied) {
                    AFBanner(BannerMessage("Problem details copied.", BannerKind.SUCCESS))
                }
            }
        }
    }
}

/** Tactile keycap centerpiece matching the AFKeyboard brand. Idle LED is always neutral (never orange). */
@Composable
private fun BrandKeycap(dimmed: Boolean) {
    val colors = LocalAFColors.current
    val keycapMarkSize = with(LocalDensity.current) { 22.dp.toSp() }
    Surface(
        modifier = Modifier
            .size(width = 112.dp, height = 88.dp)
            .alpha(if (dimmed) 0.58f else 1f)
            .clearAndSetSemantics {},
        shape = RoundedCornerShape(18.dp),
        color = colors.keyBase,
        border = BorderStroke(1.dp, colors.keyEdge),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 11.dp),
            shape = RoundedCornerShape(13.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.windowBorder),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .align(Alignment.TopEnd)
                        .background(colors.idleLed, CircleShape),
                )
                Text(
                    text = "AF",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = keycapMarkSize, lineHeight = keycapMarkSize),
                    color = colors.primaryInk,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

@Composable
private fun MissingItemCard(
    title: String,
    description: String,
    buttonLabel: String,
    onFix: () -> Unit,
) {
    val colors = LocalAFColors.current
    AFCard {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.primaryInk,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.mutedText,
        )
        AFPrimaryButton(
            text = buttonLabel,
            onClick = onFix,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StatusRow(label: String, ready: Boolean) {
    val colors = LocalAFColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.primaryInk,
            modifier = Modifier.weight(1f),
        )
        AFBadge(
            text = if (ready) "Ready" else "Missing",
            kind = if (ready) BannerKind.SUCCESS else BannerKind.ERROR,
        )
    }
}
