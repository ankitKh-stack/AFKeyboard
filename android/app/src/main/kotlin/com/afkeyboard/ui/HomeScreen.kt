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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.afkeyboard.R

@Composable
fun HomeScreen(
    hasKeys: Boolean,
    microphoneOn: Boolean,
    accessibilityOn: Boolean,
    onOpenSettings: () -> Unit,
    onAllowMicrophone: () -> Unit,
    onOpenAccessibility: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAFColors.current
    val ready = hasKeys && microphoneOn && accessibilityOn

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.primaryInk,
            modifier = Modifier.semantics { heading() },
        )

        AFCard {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BrandKeycap(dimmed = !ready)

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

        if (!ready) {
            if (!hasKeys) {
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

        AFCard {
            Text(
                text = "Status",
                style = MaterialTheme.typography.titleMedium,
                color = colors.primaryInk,
                modifier = Modifier.semantics { heading() },
            )
            StatusRow(label = "API keys", ready = hasKeys)
            StatusRow(label = "Microphone", ready = microphoneOn)
            StatusRow(label = "Accessibility service", ready = accessibilityOn)
        }
    }
}

/** Tactile keycap centerpiece matching the AFKeyboard brand. Idle LED is always neutral (never orange). */
@Composable
private fun BrandKeycap(dimmed: Boolean) {
    val colors = LocalAFColors.current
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
                    style = MaterialTheme.typography.titleLarge,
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
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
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
