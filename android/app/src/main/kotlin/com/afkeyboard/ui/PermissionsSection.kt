package com.afkeyboard.ui

import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.afkeyboard.R

@Composable
fun PermissionsSection(microphoneOn: Boolean, accessibilityOn: Boolean, allowMicrophone: () -> Unit, openAccessibility: () -> Unit) {
    Text("Permissions", style = MaterialTheme.typography.headlineSmall)
    if (microphoneOn) Text("Microphone is allowed.")
    else Button(allowMicrophone) { Text("Allow microphone") }

    Text(stringResource(R.string.accessibility_use))
    if (accessibilityOn) Text("Accessibility is on.")
    else Button(openAccessibility) { Text("Turn on in Accessibility settings") }
}
