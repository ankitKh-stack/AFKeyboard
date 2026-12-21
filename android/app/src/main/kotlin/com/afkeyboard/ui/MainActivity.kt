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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.afkeyboard.pipeline.ApiKeyChecker
import com.afkeyboard.pipeline.UrlConnectionHttp
import com.afkeyboard.settings.ApiKeySettings
import com.afkeyboard.settings.ApiKeyStore
import com.afkeyboard.settings.SettingsStore
import com.afkeyboard.settings.VocabularyStore

private enum class Tab(val label: String) {
    HOME("Home"),
    VOCABULARY("Vocabulary"),
    SETTINGS("Settings"),
}

class MainActivity : ComponentActivity() {
    private var microphoneOn by mutableStateOf(false)
    private var accessibilityOn by mutableStateOf(false)
    private var resumeTick by mutableIntStateOf(0)

    private val askForMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        microphoneOn = granted
        if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val apiKeySettings = ApiKeySettings(ApiKeyStore(this), ApiKeyChecker(UrlConnectionHttp))
        val settingsStore = SettingsStore(this)
        val vocabularyStore = VocabularyStore(this)

        setContent {
            AFKeyboardTheme {
                val colors = LocalAFColors.current
                var currentTab by rememberSaveable { mutableStateOf(Tab.HOME) }
                var hasKeys by rememberSaveable { mutableStateOf(false) }

                LaunchedEffect(apiKeySettings, resumeTick) {
                    hasKeys = apiKeySettings.load() != null
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = colors.windowBackground,
                    bottomBar = {
                        NavigationBar(
                            containerColor = colors.cardBackground,
                            tonalElevation = 0.dp,
                        ) {
                            Tab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = {},
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedTextColor = colors.primaryInk,
                                        unselectedTextColor = colors.mutedText,
                                        indicatorColor = colors.secondaryButtonBackground,
                                    ),
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    val contentModifier = Modifier.padding(innerPadding)
                    when (currentTab) {
                        Tab.HOME -> HomeScreen(
                            hasKeys = hasKeys,
                            microphoneOn = microphoneOn,
                            accessibilityOn = accessibilityOn,
                            onOpenSettings = { currentTab = Tab.SETTINGS },
                            onAllowMicrophone = { askForMicrophone.launch(Manifest.permission.RECORD_AUDIO) },
                            onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            modifier = contentModifier,
                        )
                        Tab.VOCABULARY -> VocabularyScreen(
                            vocabularyStore = vocabularyStore,
                            modifier = contentModifier,
                        )
                        Tab.SETTINGS -> SettingsScreen(
                            apiKeySettings = apiKeySettings,
                            settingsStore = settingsStore,
                            onKeysSaved = { hasKeys = true },
                            modifier = contentModifier,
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
        resumeTick++
    }
}
