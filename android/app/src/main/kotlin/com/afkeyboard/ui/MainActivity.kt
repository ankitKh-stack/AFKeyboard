package com.afkeyboard.ui

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.afkeyboard.pipeline.ApiKeyChecker
import com.afkeyboard.pipeline.UrlConnectionHttp
import com.afkeyboard.settings.ApiKeySettings
import com.afkeyboard.settings.ApiKeyStore

class MainActivity : ComponentActivity() {
    private var microphoneOn by mutableStateOf(false)
    private var accessibilityOn by mutableStateOf(false)

    private val askForMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        // Once refused for good, Android no longer asks: only its settings page can allow it.
        if (!allowed && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val keys = ApiKeySettings(ApiKeyStore(this), ApiKeyChecker(UrlConnectionHttp))
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        Arrangement.spacedBy(12.dp),
                    ) {
                        ApiKeysSection(keys)
                        PermissionsSection(
                            microphoneOn, accessibilityOn,
                            allowMicrophone = { askForMicrophone.launch(Manifest.permission.RECORD_AUDIO) },
                            openAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        microphoneOn = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        accessibilityOn = getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
    }
}
